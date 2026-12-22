package com.example.datatrust.suite;

import com.example.datatrust.common.QueueNames;
import com.example.datatrust.gate.AcceptanceService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jms.annotation.JmsListener;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.stereotype.Service;

/**
 * M3 的 JMS 异步运行编排。
 *
 * <p>路径：{@link #submit(long)} 只把 runId 投到 {@code quality.run.queue}，HTTP 线程立刻返回；
 * {@link #onRunMessage(String)} 在监听线程里把运行按“用例 × 已声明的引擎实现”逐项交给
 * {@link CaseRunner}，单条失败由 CaseRunner 落成 ERROR，本类不碰 {@code test_result}。
 *
 * <p>关键取舍：
 * <ul>
 *   <li>幂等靠两层：进程内 {@link #active} 挡住重复消息，数据库状态挡住已结束的运行；
 *       状态流转全部在 run 级锁内完成，避免与取消线程互相覆盖。</li>
 *   <li>重试只针对“编排单位抛出的异常”（如加载上下文、落进度失败）。数据结果是
 *       PASS / FAIL / ERROR 都是正常产出，不重试、不把整次运行拖成 FAILED。</li>
 *   <li>重试次数用尽：test_run=FAILED，并把 runId 投到 {@code quality.run.dlq}。</li>
 *   <li>取消：先把数据库置 CANCELLED（因此 5 秒内一定能看到终态），再标记本地句柄并
 *       interrupt 工作线程；执行循环在每项之间检查取消，已经开始的阻塞查询由 JDBC 驱动
 *       的 interrupt 行为决定何时返回，返回后结果也不再计入进度。</li>
 *   <li>进度以“用例”为单位：一个用例声明的所有实现项都结束（无论 PASS/FAIL/ERROR）
 *       才 completed+1，与 test_run.total_cases=17 及前端显示一致；Gate 的 33 个
 *       实现级证据行仍由 CaseRunner 逐项写入。</li>
 *   <li>收尾：终态 SUCCESS / FAILED 落库后调用 {@link AcceptanceService#onRunFinished(long)}
 *       （先同步问题台账，再判 Gate）；取消不判 Gate。</li>
 * </ul>
 */
@Service
public class JmsRunOrchestrator implements RunOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(JmsRunOrchestrator.class);

    /** 首次执行之外再重试 2 次：共 3 次尝试。 */
    static final int MAX_RETRIES = 2;
    static final long DEFAULT_RETRY_BACKOFF_MS = 100L;

    private final TestRunRepository runs;
    private final TestSuiteRepository suites;
    private final QueryCaseRepository cases;
    private final CasePlanner casePlanner;
    private final CaseRunner caseRunner;
    private final AcceptanceService acceptance;
    private final JmsTemplate jms;
    private final ObjectMapper json;
    private final long retryBackoffMs;

    /** 正在执行（含重试等待）的运行；同 runId 的第二条消息看到它就当重复消息忽略。 */
    private final ConcurrentMap<Long, RunHandle> active = new ConcurrentHashMap<>();
    /** 每个 run 一把锁：状态流转、取消、进度保存都在这把锁里，防止互相覆盖。 */
    private final ConcurrentMap<Long, Object> runLocks = new ConcurrentHashMap<>();

    @Autowired
    public JmsRunOrchestrator(
            TestRunRepository runs,
            TestSuiteRepository suites,
            QueryCaseRepository cases,
            CasePlanner casePlanner,
            CaseRunner caseRunner,
            AcceptanceService acceptance,
            JmsTemplate jms,
            ObjectMapper json) {
        this(runs, suites, cases, casePlanner, caseRunner, acceptance, jms, json, DEFAULT_RETRY_BACKOFF_MS);
    }

    /** 测试用：缩短重试等待。 */
    JmsRunOrchestrator(
            TestRunRepository runs,
            TestSuiteRepository suites,
            QueryCaseRepository cases,
            CasePlanner casePlanner,
            CaseRunner caseRunner,
            AcceptanceService acceptance,
            JmsTemplate jms,
            ObjectMapper json,
            long retryBackoffMs) {
        this.runs = runs;
        this.suites = suites;
        this.cases = cases;
        this.casePlanner = casePlanner;
        this.caseRunner = caseRunner;
        this.acceptance = acceptance;
        this.jms = jms;
        this.json = json;
        this.retryBackoffMs = Math.max(0L, retryBackoffMs);
    }

    // ------------------------------------------------------------------
    // RunOrchestrator
    // ------------------------------------------------------------------

    @Override
    public void submit(long runId) {
        TestRun run = runs.findById(runId).orElse(null);
        if (run == null) {
            log.warn("提交运行 {} 失败：运行不存在", runId);
            return;
        }
        RunState state = RunState.valueOf(run.getStatus());
        if (state != RunState.PENDING) {
            // 幂等：重复提交已在执行或已结束的运行不重复投递。
            return;
        }
        jms.convertAndSend(QueueNames.RUN_QUEUE, Long.toString(runId));
    }

    @Override
    public void cancel(long runId) {
        Object lock = lockFor(runId);
        synchronized (lock) {
            TestRun run = runs.findById(runId).orElse(null);
            if (run == null) {
                return;
            }
            RunState state = RunState.valueOf(run.getStatus());
            if (RunStateMachine.terminal(state)) {
                return; // 已结束的运行再次取消是幂等的，不改终态
            }
            RunStateMachine.transition(state, RunState.CANCELLED);
            run.setStatus(RunState.CANCELLED.name());
            run.setFinishedAt(Instant.now());
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("outcome", "CANCELLED");
            summary.put("reason", "CANCELLED_BY_USER");
            summary.put("completedCases", run.getCompletedCases());
            summary.put("totalCases", run.getTotalCases());
            run.setSummary(writeSummary(summary));
            runs.save(run);

            RunHandle handle = active.get(runId);
            if (handle != null) {
                handle.cancel();
            }
        }
    }

    @Override
    public RunProgress progress(long runId) {
        TestRun run = runs.findById(runId).orElseThrow(() ->
                new IllegalArgumentException("运行不存在：" + runId));
        Instant updatedAt = run.getFinishedAt() != null
                ? run.getFinishedAt()
                : run.getStartedAt() != null ? run.getStartedAt() : run.getCreatedAt();
        return new RunProgress(
                run.getId(),
                RunState.valueOf(run.getStatus()),
                run.getCompletedCases(),
                run.getTotalCases(),
                updatedAt);
    }

    // ------------------------------------------------------------------
    // JMS 消费
    // ------------------------------------------------------------------

    /**
     * 消费一条运行消息。消息体是 runId 的十进制字符串。
     *
     * <p>重复消息是正常情况（至少一次投递）；只有真正认领到运行的那一条才执行。
     */
    @JmsListener(destination = QueueNames.RUN_QUEUE)
    public void onRunMessage(String payload) {
        Long runId = parseRunId(payload);
        if (runId == null) {
            log.error("运行消息不是合法 runId：{}，转入死信队列", payload);
            sendToDeadLetter(String.valueOf(payload));
            return;
        }

        RunHandle handle = claim(runId);
        if (handle == null) {
            return; // 重复消息 / 已终态 / 不存在
        }

        try {
            runWithRetries(runId, handle);
        } finally {
            synchronized (lockFor(runId)) {
                active.remove(runId, handle);
            }
            // 取消会 interrupt 监听线程；归还线程池前清掉中断标记。
            Thread.interrupted();
        }
    }

    /**
     * 认领一次运行：PENDING → RUNNING；RUNNING 但没有活动句柄时视为上次执行崩溃后的恢复。
     * 已终态或已有活动执行 → 返回 null，重复消息就此结束。
     */
    private RunHandle claim(long runId) {
        Object lock = lockFor(runId);
        synchronized (lock) {
            if (active.containsKey(runId)) {
                log.info("运行 {} 已在执行，忽略重复消息", runId);
                return null;
            }
            TestRun run = runs.findById(runId).orElse(null);
            if (run == null) {
                log.warn("运行 {} 不存在，忽略消息", runId);
                return null;
            }
            RunState state = RunState.valueOf(run.getStatus());
            if (RunStateMachine.terminal(state)) {
                log.info("运行 {} 已是终态 {}，忽略重复消息", runId, state);
                return null;
            }
            if (state == RunState.PENDING) {
                RunStateMachine.transition(state, RunState.RUNNING);
                run.setStatus(RunState.RUNNING.name());
                run.setStartedAt(Instant.now());
                run.setCompletedCases(0);
                runs.save(run);
            } else {
                log.warn("运行 {} 处于 RUNNING 但没有活动执行，按断点恢复（completedCases={}）",
                        runId, run.getCompletedCases());
            }
            RunHandle handle = new RunHandle(runId, Thread.currentThread());
            active.put(runId, handle);
            return handle;
        }
    }

    private void runWithRetries(long runId, RunHandle handle) {
        int attempt = 0;
        while (true) {
            attempt++;
            try {
                executeAttempt(runId, handle);
                if (handle.isCancelled()) {
                    return;
                }
                if (completeSuccess(runId, handle, attempt)
                        && runs.findById(runId).orElseThrow().getFocusedCase() == null) {
                    try {
                        acceptance.onRunFinished(runId);
                    } catch (RuntimeException ex) {
                        // 运行本身已经完成；验收收尾失败只记录，不让 JMS 把已成功的运行再跑一遍。
                        log.error("运行 {} 已 SUCCESS，但验收收尾（问题台账 / Gate）失败", runId, ex);
                    }
                }
                return;
            } catch (RuntimeException ex) {
                if (handle.isCancelled()) {
                    return;
                }
                if (attempt > MAX_RETRIES) {
                    log.error("运行 {} 执行失败且已重试 {} 次，进入死信队列", runId, MAX_RETRIES, ex);
                    failAfterRetries(runId, handle, attempt, ex);
                    return;
                }
                log.warn("运行 {} 第 {} 次尝试失败，准备第 {} 次尝试", runId, attempt, attempt + 1, ex);
                if (!waitBeforeRetry(handle)) {
                    return;
                }
            }
        }
    }

    /**
     * 一次尝试：从已完成的用例之后继续。一个用例内按声明顺序走完全部实现项，再保存
     * completedCases+1，因此进度只增不减；重试用例可能重跑该用例已经写过的实现项，
     * ResultRecorder 按 (run, case, engine) upsert，不会产生重复证据。
     */
    private void executeAttempt(long runId, RunHandle handle) {
        TestRun run = runs.findById(runId).orElseThrow(() ->
                new IllegalStateException("运行不存在：" + runId));
        RunState state = RunState.valueOf(run.getStatus());
        if (state == RunState.CANCELLED) {
            return;
        }
        if (state != RunState.RUNNING) {
            throw new IllegalRunTransitionException("运行 " + runId + " 处于 " + state + "，不能执行");
        }
        TestSuite suite = suites.findById(run.getSuiteId()).orElseThrow(() ->
                new IllegalStateException("套件不存在：" + run.getSuiteId()));
        List<QueryCase> caseList = run.scope(cases.findBySuiteIdOrderByQueryIdAsc(run.getSuiteId()));
        int total = caseList.size();
        int alreadyDone = Math.max(0, Math.min(run.getCompletedCases(), total));

        for (int i = alreadyDone; i < total; i++) {
            if (handle.isCancelled()) {
                return;
            }
            QueryCase queryCase = caseList.get(i);
            List<String> engines = casePlanner.implementations(queryCase);
            for (String engine : engines) {
                if (handle.isCancelled()) {
                    return;
                }
                // 唯一执行入口：组装 → 执行 → 对齐 → 比较 → 写 test_result 都在 CaseRunner 内。
                // 单条数据结果（PASS/FAIL/ERROR）不回滚整体运行；只有这里抛出的基础设施异常才重试。
                caseRunner.run(run, suite, queryCase, engine);
            }
            synchronized (lockFor(runId)) {
                if (handle.isCancelled()) {
                    return;
                }
                TestRun fresh = runs.findById(runId).orElseThrow(() ->
                        new IllegalStateException("运行不存在：" + runId));
                if (RunState.valueOf(fresh.getStatus()) != RunState.RUNNING) {
                    return;
                }
                fresh.setCompletedCases(i + 1);
                runs.save(fresh);
            }
        }
    }

    /** @return true 表示真的落成了 SUCCESS，调用方需要继续做验收收尾。 */
    private boolean completeSuccess(long runId, RunHandle handle, int attempts) {
        synchronized (lockFor(runId)) {
            if (handle.isCancelled()) {
                return false;
            }
            TestRun run = runs.findById(runId).orElseThrow(() ->
                    new IllegalStateException("运行不存在：" + runId));
            RunState state = RunState.valueOf(run.getStatus());
            if (state == RunState.CANCELLED) {
                return false;
            }
            RunStateMachine.transition(state, RunState.SUCCESS);
            run.setStatus(RunState.SUCCESS.name());
            run.setCompletedCases(run.getTotalCases());
            run.setFinishedAt(Instant.now());
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("outcome", "COMPLETED");
            summary.put("attempts", attempts);
            summary.put("completedCases", run.getCompletedCases());
            summary.put("totalCases", run.getTotalCases());
            run.setSummary(writeSummary(summary));
            runs.save(run);
            return true;
        }
    }

    private void failAfterRetries(long runId, RunHandle handle, int attempts, RuntimeException lastError) {
        boolean movedToDlq;
        synchronized (lockFor(runId)) {
            if (handle.isCancelled()) {
                return;
            }
            TestRun run = runs.findById(runId).orElse(null);
            if (run == null) {
                return;
            }
            RunState state = RunState.valueOf(run.getStatus());
            if (state != RunState.RUNNING) {
                return; // 已被其它路径结束（例如取消）
            }
            RunStateMachine.transition(state, RunState.FAILED);
            run.setStatus(RunState.FAILED.name());
            run.setFinishedAt(Instant.now());
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("outcome", "FAILED");
            summary.put("reason", "RETRIES_EXHAUSTED");
            summary.put("attempts", attempts);
            summary.put("completedCases", run.getCompletedCases());
            summary.put("totalCases", run.getTotalCases());
            summary.put("error", describe(lastError));
            run.setSummary(writeSummary(summary));
            runs.save(run);
            movedToDlq = true;
        }
        if (movedToDlq) {
            sendToDeadLetter(Long.toString(runId));
        }
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    private boolean waitBeforeRetry(RunHandle handle) {
        if (retryBackoffMs <= 0) {
            return !handle.isCancelled();
        }
        try {
            Thread.sleep(retryBackoffMs);
            return !handle.isCancelled();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void sendToDeadLetter(String payload) {
        try {
            jms.convertAndSend(QueueNames.RUN_DLQ, payload);
        } catch (RuntimeException ex) {
            log.error("投递死信队列 {} 失败，payload={}", QueueNames.RUN_DLQ, payload, ex);
        }
    }

    private Object lockFor(long runId) {
        return runLocks.computeIfAbsent(runId, ignored -> new Object());
    }

    private static Long parseRunId(String payload) {
        if (payload == null) {
            return null;
        }
        try {
            return Long.parseLong(payload.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String writeSummary(Map<String, Object> summary) {
        try {
            return json.writeValueAsString(summary);
        } catch (JsonProcessingException ex) {
            log.warn("运行摘要序列化失败，写入最小摘要", ex);
            return "{\"outcome\":\"" + summary.getOrDefault("outcome", "UNKNOWN") + "\"}";
        }
    }

    private static String describe(RuntimeException ex) {
        String message = ex.getMessage();
        String text = ex.getClass().getSimpleName() + (message == null ? "" : ": " + message);
        return text.length() > 500 ? text.substring(0, 500) : text;
    }

    /** 一次运行在进程内的取消句柄。字段都是 volatile，供 HTTP 线程与监听线程共享。 */
    private static final class RunHandle {
        private final long runId;
        private final Thread worker;
        private volatile boolean cancelled;

        private RunHandle(long runId, Thread worker) {
            this.runId = runId;
            this.worker = worker;
        }

        private boolean isCancelled() {
            return cancelled;
        }

        private void cancel() {
            cancelled = true;
            worker.interrupt();
            log.info("已请求取消运行 {}（线程 {}）", runId, worker.getName());
        }
    }
}
