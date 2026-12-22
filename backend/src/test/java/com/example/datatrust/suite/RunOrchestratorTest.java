package com.example.datatrust.suite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.datatrust.common.QueueNames;
import com.example.datatrust.gate.AcceptanceService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jms.annotation.JmsListener;
import org.springframework.jms.core.JmsTemplate;

/**
 * M3 编排的五个必答问题：幂等、部分失败、重试/DLQ、取消、进度；外加状态机与消息入口。
 *
 * <p>全部用替身，不连数据库、不连 broker、不需要 Docker。
 */
class RunOrchestratorTest {

    private static final long SUITE_ID = 10L;

    private final ObjectMapper json = new ObjectMapper();
    private final Map<Long, TestRun> store = new ConcurrentHashMap<>();
    private final List<QueryCase> caseList = new ArrayList<>();
    private final Map<String, List<String>> engines = new LinkedHashMap<>();

    private TestRunRepository runs;
    private TestSuiteRepository suites;
    private QueryCaseRepository cases;
    private CasePlanner planner;
    private CaseRunner runner;
    private AcceptanceService acceptance;
    private JmsTemplate jms;
    private TestSuite suite;
    private JmsRunOrchestrator orchestrator;

    @BeforeEach
    void setUp() {
        runs = mock(TestRunRepository.class);
        when(runs.findById(anyLong())).thenAnswer(invocation ->
                Optional.ofNullable(store.get(invocation.getArgument(0))));
        when(runs.save(any(TestRun.class))).thenAnswer(invocation -> {
            TestRun run = invocation.getArgument(0);
            store.put(run.getId(), run);
            return run;
        });

        suite = new TestSuite();
        suite.setId(SUITE_ID);
        suite.setName("movie-dw");
        suite.setVersion("20261202");
        suites = mock(TestSuiteRepository.class);
        when(suites.findById(SUITE_ID)).thenReturn(Optional.of(suite));

        cases = mock(QueryCaseRepository.class);
        when(cases.findBySuiteIdOrderByQueryIdAsc(SUITE_ID)).thenAnswer(invocation -> List.copyOf(caseList));

        planner = mock(CasePlanner.class);
        when(planner.implementations(any(QueryCase.class))).thenAnswer(invocation -> {
            QueryCase queryCase = invocation.getArgument(0);
            return engines.getOrDefault(queryCase.getQueryId(), List.of());
        });

        runner = mock(CaseRunner.class);
        when(runner.run(any(TestRun.class), any(TestSuite.class), any(QueryCase.class), anyString()))
                .thenReturn(pass("B01", "postgres"));
        acceptance = mock(AcceptanceService.class);
        jms = mock(JmsTemplate.class);

        orchestrator = new JmsRunOrchestrator(
                runs, suites, cases, planner, runner, acceptance, jms, json, 1L);
    }

    private TestRun newRun(long id, int total) {
        TestRun run = new TestRun();
        run.setId(id);
        run.setSuiteId(SUITE_ID);
        run.setStatus(RunState.PENDING.name());
        run.setTriggeredBy("MANUAL");
        run.setTotalCases(total);
        run.setCompletedCases(0);
        run.setSummary("{}");
        run.setCreatedAt(Instant.now());
        store.put(id, run);
        return run;
    }

    private QueryCase addCase(String queryId, String... implementations) {
        QueryCase queryCase = new QueryCase();
        queryCase.setId((long) (caseList.size() + 1));
        queryCase.setSuiteId(SUITE_ID);
        queryCase.setQueryId(queryId);
        queryCase.setDefinition("{\"implementations\":[]}");
        caseList.add(queryCase);
        engines.put(queryId, List.of(implementations));
        return queryCase;
    }

    private static CaseOutcome pass(String caseId, String engine) {
        return new CaseOutcome(caseId, engine, "PASS", 1, 1L, "LIVE", null);
    }

    // ------------------------------------------------------------------
    // 1. 幂等
    // ------------------------------------------------------------------

    @Test
    void focusedRunUsesOnlyFrozenCaseAndDoesNotReconcileOrGate() {
        var run=newRun(14L,1);
        addCase("B01","hive");
        var original=addCase("B03","postgres","neo4j");
        run.focus(TestRun.snapshot(original,"{\"params\":{\"granularity\":\"quarter\"}}"));
        orchestrator.onRunMessage("14");
        orchestrator.onRunMessage("14");

        var captured=org.mockito.ArgumentCaptor.forClass(QueryCase.class);
        verify(runner,times(2)).run(any(),any(),captured.capture(),anyString());
        assertThat(captured.getAllValues()).allSatisfy(c -> {
            assertThat(c.getQueryId()).isEqualTo("B03");
            assertThat(c.getDefinition()).contains("quarter");
            assertThat(c.getId()).isEqualTo(original.getId());
        });
        assertThat(original.getDefinition()).doesNotContain("quarter");
        assertThat(run.getCompletedCases()).isEqualTo(1);
        verify(acceptance,never()).onRunFinished(anyLong());
    }

    @Test
    void theSameRunDeliveredThreeTimesIsExecutedOnlyOnce() {
        newRun(7L, 2);
        addCase("B01", "postgres", "hive");
        addCase("B02", "postgres");

        orchestrator.onRunMessage("7");
        orchestrator.onRunMessage("7");
        orchestrator.onRunMessage("7");

        // 17 个用例 × 33 个实现项：这里两个用例、三项实现只应各执行一次。
        verify(runner, times(3)).run(any(TestRun.class), any(TestSuite.class), any(QueryCase.class), anyString());
        verify(acceptance, times(1)).onRunFinished(7L);
        assertThat(store.get(7L).getStatus()).isEqualTo("SUCCESS");
        assertThat(store.get(7L).getCompletedCases()).isEqualTo(2);

        RunProgress progress = orchestrator.progress(7L);
        assertThat(progress.state()).isEqualTo(RunState.SUCCESS);
        assertThat(progress.completed()).isEqualTo(2);
        assertThat(progress.total()).isEqualTo(2);
        assertThat(progress.updatedAt()).isNotNull();
    }

    @Test
    void submitSendsTheRunToTheQueueAndIsNoOpAfterTheRunIsTerminal() {
        newRun(13L, 1);

        orchestrator.submit(13L);
        verify(jms, times(1)).convertAndSend(QueueNames.RUN_QUEUE, "13");

        store.get(13L).setStatus(RunState.SUCCESS.name());
        orchestrator.submit(13L);
        orchestrator.submit(13L);
        verify(jms, times(1)).convertAndSend(QueueNames.RUN_QUEUE, "13");
    }

    @Test
    void theListenerConsumesTheSharedRunQueueName() throws Exception {
        JmsListener annotation = JmsRunOrchestrator.class
                .getMethod("onRunMessage", String.class)
                .getAnnotation(JmsListener.class);
        assertThat(annotation).isNotNull();
        assertThat(annotation.destination()).isEqualTo(QueueNames.RUN_QUEUE);
    }

    // ------------------------------------------------------------------
    // 2. 部分失败
    // ------------------------------------------------------------------

    @Test
    void oneCaseErrorDoesNotFailTheWholeRun() {
        newRun(8L, 2);
        addCase("B01", "postgres");
        addCase("B02", "postgres");
        when(runner.run(any(TestRun.class), any(TestSuite.class), any(QueryCase.class), anyString()))
                .thenAnswer(invocation -> {
                    QueryCase queryCase = invocation.getArgument(2);
                    if ("B01".equals(queryCase.getQueryId())) {
                        return new CaseOutcome("B01", "postgres", "ERROR", 0, 1L, "LIVE", "boom");
                    }
                    return pass("B02", "postgres");
                });

        orchestrator.onRunMessage("8");

        assertThat(store.get(8L).getStatus()).isEqualTo("SUCCESS");
        assertThat(store.get(8L).getCompletedCases()).isEqualTo(2);
        // ERROR 是数据结果，不触发基础设施重试。
        verify(runner, times(2)).run(any(TestRun.class), any(TestSuite.class), any(QueryCase.class), anyString());
        verify(acceptance, times(1)).onRunFinished(8L);
    }

    // ------------------------------------------------------------------
    // 3. 重试 / DLQ
    // ------------------------------------------------------------------

    @Test
    void afterTwoRetriesTheRunIsFailedAndTheRunIdGoesToTheDeadLetterQueue() {
        newRun(9L, 1);
        addCase("B01", "postgres");
        when(runner.run(any(TestRun.class), any(TestSuite.class), any(QueryCase.class), anyString()))
                .thenThrow(new IllegalStateException("infrastructure boom"));

        orchestrator.onRunMessage("9");

        verify(runner, times(3)).run(any(TestRun.class), any(TestSuite.class), any(QueryCase.class), anyString());
        verify(jms, times(1)).convertAndSend(QueueNames.RUN_DLQ, "9");
        verify(acceptance, never()).onRunFinished(anyLong());
        TestRun run = store.get(9L);
        assertThat(run.getStatus()).isEqualTo("FAILED");
        assertThat(run.getFinishedAt()).isNotNull();
        assertThat(run.getCompletedCases()).isEqualTo(0);
        assertThat(run.getSummary()).contains("RETRIES_EXHAUSTED").contains("\"attempts\":3");
        assertThat(orchestrator.progress(9L).state()).isEqualTo(RunState.FAILED);
    }

    @Test
    void retryResumesFromTheNextCaseAndKeepsCompletedMonotonic() {
        newRun(10L, 2);
        addCase("B01", "postgres");
        addCase("B02", "postgres");
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        List<Integer> completedSeen = Collections.synchronizedList(new ArrayList<>());
        AtomicBoolean firstB02 = new AtomicBoolean(true);

        when(runner.run(any(TestRun.class), any(TestSuite.class), any(QueryCase.class), anyString()))
                .thenAnswer(invocation -> {
                    QueryCase queryCase = invocation.getArgument(2);
                    String caseId = queryCase.getQueryId();
                    calls.add(caseId);
                    completedSeen.add(orchestrator.progress(10L).completed());
                    if ("B02".equals(caseId) && firstB02.compareAndSet(true, false)) {
                        throw new IllegalStateException("transient");
                    }
                    return pass(caseId, "postgres");
                });

        orchestrator.onRunMessage("10");

        assertThat(calls).containsExactly("B01", "B02", "B02");
        assertThat(completedSeen).containsExactly(0, 1, 1);
        assertThat(store.get(10L).getStatus()).isEqualTo("SUCCESS");
        assertThat(store.get(10L).getCompletedCases()).isEqualTo(2);
        verify(acceptance, times(1)).onRunFinished(10L);
    }

    // ------------------------------------------------------------------
    // 4. 取消
    // ------------------------------------------------------------------

    @Test
    void cancellingARunningRunTurnsItCancelledImmediatelyAndCannotBeOverwritten() throws Exception {
        newRun(11L, 2);
        addCase("B01", "postgres");
        addCase("B02", "postgres");
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(runner.run(any(TestRun.class), any(TestSuite.class), any(QueryCase.class), anyString()))
                .thenAnswer(invocation -> {
                    entered.countDown();
                    // 模拟不能立即响应 interrupt 的阻塞查询：不抛出中断，继续等放行。
                    while (release.getCount() > 0) {
                        try {
                            release.await();
                        } catch (InterruptedException ignored) {
                            // 由编排层在查询返回后检查取消标记并停下
                        }
                    }
                    return pass("B01", "postgres");
                });

        Thread worker = new Thread(() -> orchestrator.onRunMessage("11"), "run-11-test");
        worker.start();
        assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();

        long cancelAt = System.nanoTime();
        orchestrator.cancel(11L);
        assertThat(Duration.ofNanos(System.nanoTime() - cancelAt)).isLessThan(Duration.ofSeconds(5));
        assertThat(orchestrator.progress(11L).state()).isEqualTo(RunState.CANCELLED);

        release.countDown();
        worker.join(3000);

        assertThat(worker.isAlive()).isFalse();
        assertThat(store.get(11L).getStatus()).isEqualTo("CANCELLED");
        assertThat(store.get(11L).getCompletedCases()).isEqualTo(0);
        verify(runner, times(1)).run(any(TestRun.class), any(TestSuite.class), any(QueryCase.class), anyString());
        verify(acceptance, never()).onRunFinished(anyLong());
    }

    @Test
    void cancellingAPendingRunMakesItsQueuedMessageANoOp() {
        newRun(12L, 1);
        addCase("B01", "postgres");

        orchestrator.cancel(12L);
        assertThat(orchestrator.progress(12L).state()).isEqualTo(RunState.CANCELLED);
        orchestrator.onRunMessage("12");

        verify(runner, never()).run(any(TestRun.class), any(TestSuite.class), any(QueryCase.class), anyString());
        verify(acceptance, never()).onRunFinished(anyLong());
        assertThat(store.get(12L).getStatus()).isEqualTo("CANCELLED");
    }

    // ------------------------------------------------------------------
    // 5. 进度 + 状态机
    // ------------------------------------------------------------------

    @Test
    void aCaseOnlyCountsAsCompletedAfterAllOfItsImplementationsRan() {
        newRun(14L, 2);
        addCase("B01", "postgres", "hive");
        addCase("B02", "hive");
        List<Integer> completedAfterCall = new ArrayList<>();
        when(runner.run(any(TestRun.class), any(TestSuite.class), any(QueryCase.class), anyString()))
                .thenAnswer(invocation -> {
                    completedAfterCall.add(orchestrator.progress(14L).completed());
                    return pass("B01", "postgres");
                });

        orchestrator.onRunMessage("14");

        assertThat(completedAfterCall).containsExactly(0, 0, 1);
        assertThat(orchestrator.progress(14L).completed()).isEqualTo(2);
        assertThat(orchestrator.progress(14L).total()).isEqualTo(2);
    }

    @Test
    void stateMachineRejectsIllegalTransitions() {
        assertThat(RunStateMachine.transition(RunState.PENDING, RunState.RUNNING)).isEqualTo(RunState.RUNNING);
        assertThat(RunStateMachine.transition(RunState.PENDING, RunState.CANCELLED)).isEqualTo(RunState.CANCELLED);
        assertThat(RunStateMachine.transition(RunState.PENDING, RunState.FAILED)).isEqualTo(RunState.FAILED);
        assertThat(RunStateMachine.transition(RunState.RUNNING, RunState.SUCCESS)).isEqualTo(RunState.SUCCESS);
        assertThat(RunStateMachine.transition(RunState.RUNNING, RunState.FAILED)).isEqualTo(RunState.FAILED);
        assertThat(RunStateMachine.transition(RunState.RUNNING, RunState.CANCELLED)).isEqualTo(RunState.CANCELLED);

        assertThatThrownBy(() -> RunStateMachine.transition(RunState.PENDING, RunState.SUCCESS))
                .isInstanceOf(IllegalRunTransitionException.class);
        assertThatThrownBy(() -> RunStateMachine.transition(RunState.RUNNING, RunState.PENDING))
                .isInstanceOf(IllegalRunTransitionException.class);
        assertThatThrownBy(() -> RunStateMachine.transition(RunState.SUCCESS, RunState.RUNNING))
                .isInstanceOf(IllegalRunTransitionException.class);
        assertThatThrownBy(() -> RunStateMachine.transition(RunState.FAILED, RunState.SUCCESS))
                .isInstanceOf(IllegalRunTransitionException.class);
        assertThatThrownBy(() -> RunStateMachine.transition(RunState.CANCELLED, RunState.SUCCESS))
                .isInstanceOf(IllegalRunTransitionException.class);
    }
}
