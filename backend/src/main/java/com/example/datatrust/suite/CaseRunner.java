package com.example.datatrust.suite;

import com.example.datatrust.compare.ComparisonEngine;
import com.example.datatrust.compare.ComparisonInput;
import com.example.datatrust.compare.ComparisonOutcome;
import com.example.datatrust.compare.KeyedComparisonEngine;
import com.example.datatrust.executor.fixture.FixtureMissingException;
import com.example.datatrust.executor.spi.EvidenceSource;
import com.example.datatrust.executor.spi.QueryExecutionException;
import com.example.datatrust.executor.spi.QueryExecutor;
import com.example.datatrust.executor.spi.QueryResult;
import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * 执行「一个用例 × 一个引擎」：组装计划 → 执行 → 列对齐 → 比较 → 落库。
 *
 * <p>这是编排层唯一需要调用的原子步骤。M3 的 {@code RunOrchestrator} 只负责遍历、
 * 并发/重试、进度与收尾，不必重复实现字段填充与错误映射。
 *
 * <p>所有失败都落成一条 {@code ERROR} 结果，不抛给调用方：一次运行的某条用例失败，
 * 不应该让整次运行崩掉，也不应该让其他用例失去证据。
 */
@Service
public class CaseRunner {

    private static final Logger log = LoggerFactory.getLogger(CaseRunner.class);

    private final TestRunRepository runs;
    private final TestSuiteRepository suites;
    private final QueryCaseRepository cases;
    private final CasePlanner planner;
    private final ResultRecorder recorder;
    private final ObjectProvider<ComparisonEngine> comparison;
    private final Map<String, QueryExecutor> executors = new HashMap<>();

    public CaseRunner(
            TestRunRepository runs,
            TestSuiteRepository suites,
            QueryCaseRepository cases,
            CasePlanner planner,
            ResultRecorder recorder,
            List<QueryExecutor> executorBeans,
            ObjectProvider<ComparisonEngine> comparison) {
        this.runs = runs;
        this.suites = suites;
        this.cases = cases;
        this.planner = planner;
        this.recorder = recorder;
        this.comparison = comparison;
        for (QueryExecutor executor : executorBeans) {
            String type = normalizeType(executor.engineType());
            QueryExecutor previous = executors.putIfAbsent(type, executor);
            if (previous != null) {
                log.warn("引擎类型 {} 有多个执行器，使用 {}，忽略 {}",
                        type,
                        previous.getClass().getSimpleName(),
                        executor.getClass().getSimpleName());
            }
        }
    }

    /** 便捷入口：按 runId + caseId 查找上下文。 */
    public CaseOutcome run(long runId, String caseId, String engine) {
        TestRun run = runs.findById(runId).orElseThrow(() ->
                new ApiException(ErrorCode.NOT_FOUND, "运行不存在：" + runId, Map.of("runId", runId)));
        TestSuite suite = suites.findById(run.getSuiteId()).orElseThrow(() ->
                new ApiException(ErrorCode.NOT_FOUND, "套件不存在：" + run.getSuiteId(),
                        Map.of("suiteId", run.getSuiteId())));
        QueryCase queryCase = cases.findBySuiteIdAndQueryId(run.getSuiteId(), caseId).orElseThrow(() ->
                new ApiException(ErrorCode.NOT_FOUND, "用例不存在：" + caseId, Map.of("caseId", caseId)));
        return run(run, suite, queryCase, engine);
    }

    /** 核心入口：编排层已有上下文时直接调用，省去三次查询。 */
    public CaseOutcome run(TestRun run, TestSuite suite, QueryCase queryCase, String engine) {
        String normalizedEngine = engine == null ? "" : engine.trim().toLowerCase();

        CasePlan plan;
        try {
            plan = planner.plan(suite, queryCase, normalizedEngine);
        } catch (CasePlanningException ex) {
            return error(run, queryCase, normalizedEngine, ex.getMessage());
        }

        QueryExecutor executor = executors.get(normalizeType(plan.engineType()));
        if (executor == null) {
            return error(run, queryCase, normalizedEngine,
                    "没有可用的 " + normalizedEngine + " 执行器（尚未交付或未注册为 Spring Bean）");
        }

        QueryResult result;
        try {
            result = executor.execute(plan.request());
        } catch (FixtureMissingException ex) {
            return skipped(run, queryCase, normalizedEngine, ex.getMessage());
        } catch (QueryExecutionException ex) {
            return error(run, queryCase, normalizedEngine, ex.getMessage());
        } catch (RuntimeException ex) {
            log.warn("{} on {} 执行异常", plan.caseId(), normalizedEngine, ex);
            return error(run, queryCase, normalizedEngine,
                    ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }

        List<List<Object>> actual;
        try {
            if (!plan.options().mapByColumnName() && !plan.golden().columns().equals(result.columns())) {
                throw new ColumnMismatchException(plan.golden().columns(), result.columns());
            }
            actual = ResultAlignment.align(plan.golden().columns(), result);
        } catch (ColumnMismatchException ex) {
            return error(run, queryCase, normalizedEngine, ex.getMessage());
        }

        ComparisonEngine comparator = comparison.getIfAvailable();
        if (comparator == null) {
            return error(run, queryCase, normalizedEngine,
                    "比较引擎未实现（ComparisonEngine 尚无 Spring Bean），无法判定一致性");
        }

        ComparisonOutcome outcome;
        try {
            ComparisonInput input = new ComparisonInput(
                    plan.caseId(), plan.golden().columns(), plan.golden().rows(), actual, plan.options());
            outcome = comparator instanceof KeyedComparisonEngine keyed
                    ? keyed.compare(input, planner.keyColumns(queryCase))
                    : comparator.compare(input);
        } catch (RuntimeException ex) {
            log.warn("{} on {} 比较失败", plan.caseId(), normalizedEngine, ex);
            return error(run, queryCase, normalizedEngine,
                    "比较失败：" + ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }

        TestResult saved = recorder.recordOutcome(run.getId(), plan, result, actual, outcome);
        return new CaseOutcome(
                plan.caseId(),
                normalizedEngine,
                saved.getStatus(),
                saved.getRowCount(),
                saved.getElapsedMs(),
                saved.getEvidenceSource(),
                outcome.pass() ? null : "结果与 golden 不一致");
    }

    private static String normalizeType(String type) {
        return type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
    }

    private CaseOutcome error(TestRun run, QueryCase queryCase, String engine, String message) {
        TestResult saved = recorder.recordError(run.getId(), queryCase.getId(), engine, message);
        return new CaseOutcome(
                queryCase.getQueryId(),
                engine,
                saved.getStatus(),
                saved.getRowCount(),
                saved.getElapsedMs(),
                EvidenceSource.LIVE,
                message);
    }

    /** 缺 recorded fixture：不是失败，也不能冒充有证据。 */
    private CaseOutcome skipped(TestRun run, QueryCase queryCase, String engine, String message) {
        TestResult saved = recorder.recordSkipped(run.getId(), queryCase.getId(), engine, message);
        return new CaseOutcome(
                queryCase.getQueryId(),
                engine,
                saved.getStatus(),
                saved.getRowCount(),
                saved.getElapsedMs(),
                saved.getEvidenceSource(),
                message);
    }
}
