package com.example.datatrust.suite;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.assertion.AssertionResult;
import com.example.datatrust.assertion.AssertionResultRepository;
import com.example.datatrust.gate.GateResult;
import com.example.datatrust.gate.GateResultRepository;
import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;
import com.example.datatrust.web.dto.AssertionResultView;
import com.example.datatrust.web.dto.CaseDiff;
import com.example.datatrust.web.dto.CaseRows;
import com.example.datatrust.web.dto.CreateRunRequest;
import com.example.datatrust.web.dto.ProgressView;
import com.example.datatrust.web.dto.RunDetail;
import com.example.datatrust.web.dto.RunResultView;
import com.example.datatrust.web.dto.RunSummary;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 运行的生命周期入口。写路径只依赖 {@link RunOrchestrator} 端口，不依赖具体编排实现。
 *
 * <p>提交运行放在事务提交之后，避免消息消费者读不到刚写入的行。
 */
@Service
public class RunService {

    private static final Logger log = LoggerFactory.getLogger(RunService.class);
    private static final Set<String> TRIGGERS = Set.of("MANUAL", "CI", "CONTRACT_CHANGE");
    private static final List<String> RESULT_STATES =
            List.of("PASS", "FAIL", "ERROR", "SKIPPED", "PENDING", "RUNNING");

    private final TestRunRepository runs;
    private final TestSuiteRepository suites;
    private final QueryCaseRepository cases;
    private final TestResultRepository results;
    private final EngineProfileRepository engines;
    private final AssertionResultRepository assertionResults;
    private final GateResultRepository gates;
    private final RunOrchestrator orchestrator;
    private final CaseDiffComposer composer;
    private final ObjectMapper json;

    public RunService(
            TestRunRepository runs,
            TestSuiteRepository suites,
            QueryCaseRepository cases,
            TestResultRepository results,
            EngineProfileRepository engines,
            AssertionResultRepository assertionResults,
            GateResultRepository gates,
            RunOrchestrator orchestrator,
            CaseDiffComposer composer,
            ObjectMapper json) {
        this.runs = runs;
        this.suites = suites;
        this.cases = cases;
        this.results = results;
        this.engines = engines;
        this.assertionResults = assertionResults;
        this.gates = gates;
        this.orchestrator = orchestrator;
        this.composer = composer;
        this.json = json;
    }

    @Transactional
    public TestRun create(CreateRunRequest request) {
        CreateRunRequest body = request == null
                ? new CreateRunRequest(null, null, null, null, null)
                : request;
        TestSuite suite = resolveSuite(body.suiteId());
        List<QueryCase> caseList = cases.findBySuiteIdOrderByQueryIdAsc(suite.getId());
        if (caseList.isEmpty()) {
            throw new ApiException(ErrorCode.CONTRACT_VIOLATION,
                    "套件没有任何用例，请先重新导入 suite.yaml",
                    Map.of("suiteId", suite.getId()));
        }

        TestRun run = new TestRun();
        run.setSuiteId(suite.getId());
        run.setStatus(RunState.PENDING.name());
        run.setTriggeredBy(normalizeTrigger(body.trigger()));
        run.setContractVersion(firstNonBlank(body.contractVersion(), suite.getVersion()));
        run.setSutBuild(body.sutBuild());
        run.setSutCommit(body.sutCommit());
        run.setTotalCases(caseList.size());
        run.setCompletedCases(0);
        run.setSummary("{}");
        return runs.save(run);
    }

    /**
     * 提交给编排器。编排失败不回滚已创建的行，而是把运行标为 {@code FAILED} 并记录原因，
     * 让调用方仍能通过 {@code GET /api/runs/{id}} 看到发生了什么。
     */
    public void submit(long runId) {
        try {
            orchestrator.submit(runId);
        } catch (RuntimeException ex) {
            log.error("提交运行 {} 失败", runId, ex);
            markFailed(runId, ex);
        }
    }

    public void cancel(long runId) {
        orchestrator.cancel(runId);
    }

    @Transactional(readOnly = true)
    public List<RunSummary> recent(int limit) {
        int size = Math.max(1, Math.min(limit, 100));
        return runs.findTop20ByOrderByCreatedAtDesc().stream()
                .limit(size)
                .map(this::toSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public RunSummary summary(long runId) {
        return toSummary(requireRun(runId));
    }

    @Transactional(readOnly = true)
    public RunDetail detail(long runId) {
        TestRun run = requireRun(runId);
        List<TestResult> rows = results.findByRunIdOrderByIdAsc(runId);
        Map<String, Integer> counts = new LinkedHashMap<>();
        RESULT_STATES.forEach(state -> counts.put(state, 0));
        rows.forEach(row -> counts.merge(row.getStatus(), 1, Integer::sum));
        return new RunDetail(toSummary(run), progress(run), counts);
    }

    @Transactional(readOnly = true)
    public List<RunResultView> results(long runId) {
        TestRun run = requireRun(runId);
        Map<Long, String> caseIds = caseIds(run.getSuiteId());
        Map<Long, String> engineNames = engineNames();
        return results.findByRunIdOrderByIdAsc(runId).stream()
                .map(row -> new RunResultView(
                        row.getId(),
                        caseIds.getOrDefault(row.getQueryCaseId(), "?"),
                        engineNames.getOrDefault(row.getEngineProfileId(), "?"),
                        row.getStatus(),
                        row.getLayer(),
                        row.getRowCount(),
                        row.getElapsedMs(),
                        row.getGoldenVersion(),
                        row.getEvidenceSource(),
                        row.isTruncated(),
                        row.getErrorMessage()))
                .toList();
    }

    @Transactional(readOnly = true)
    public CaseRows rows(long runId, String caseId, String source, int offset, int limit) {
        return composer.rows(requireRun(runId), caseId, source, offset, limit);
    }

    @Transactional(readOnly = true)
    public List<CaseDiff> diffs(long runId) {
        return composer.composeAll(requireRun(runId));
    }

    @Transactional(readOnly = true)
    public List<AssertionResultView> assertions(long runId) {
        requireRun(runId);
        return assertionResults.findByRunIdOrderByIdAsc(runId).stream()
                .map(this::toAssertionView)
                .toList();
    }

    // ------------------------------------------------------------------
    // 内部
    // ------------------------------------------------------------------

    private TestSuite resolveSuite(Long suiteId) {
        if (suiteId != null) {
            return suites.findById(suiteId).orElseThrow(() ->
                    new ApiException(ErrorCode.NOT_FOUND, "套件不存在：" + suiteId, Map.of("suiteId", suiteId)));
        }
        return suites.findTopByOrderByCreatedAtDesc().orElseThrow(() ->
                new ApiException(ErrorCode.NOT_FOUND,
                        "还没有导入任何套件，请先调用 POST /api/suites/import"));
    }

    private TestRun requireRun(long runId) {
        return runs.findById(runId).orElseThrow(() ->
                new ApiException(ErrorCode.NOT_FOUND, "运行不存在：" + runId, Map.of("runId", runId)));
    }

    private void markFailed(long runId, RuntimeException ex) {
        runs.findById(runId).ifPresent(run -> {
            run.setStatus(RunState.FAILED.name());
            run.setFinishedAt(Instant.now());
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("error", String.valueOf(ex.getMessage()));
            run.setSummary(writeJson(summary));
            runs.save(run);
        });
    }

    private ProgressView progress(TestRun run) {
        try {
            RunProgress progress = orchestrator.progress(run.getId());
            if (progress != null) {
                return new ProgressView(
                        progress.state().name(),
                        progress.completed(),
                        progress.total(),
                        progress.updatedAt());
            }
        } catch (RuntimeException ex) {
            log.warn("读取运行 {} 进度失败，回退到数据库状态", run.getId(), ex);
        }
        return new ProgressView(
                run.getStatus(),
                run.getCompletedCases(),
                run.getTotalCases(),
                run.getFinishedAt() != null ? run.getFinishedAt() : run.getCreatedAt());
    }

    private RunSummary toSummary(TestRun run) {
        String suiteName = suites.findById(run.getSuiteId())
                .map(TestSuite::getName)
                .orElse("unknown");
        String gate = gates.findTopByRunIdOrderByCreatedAtDesc(run.getId())
                .map(GateResult::getDecision)
                .orElse(null);

        Map<Long, String> engineNames = engineNames();
        int passed = 0;
        int failed = 0;
        int error = 0;
        Set<String> usedEngines = new LinkedHashSet<>();
        Map<Long, List<String>> statusesByCase = new LinkedHashMap<>();
        for (TestResult row : results.findByRunIdOrderByIdAsc(run.getId())) {
            switch (row.getStatus()) {
                case "PASS" -> passed++;
                case "FAIL" -> failed++;
                case "ERROR" -> error++;
                default -> { }
            }
            usedEngines.add(engineNames.getOrDefault(row.getEngineProfileId(), "?"));
            statusesByCase
                    .computeIfAbsent(row.getQueryCaseId(), key -> new ArrayList<>())
                    .add(row.getStatus());
        }

        int passedCases = 0;
        int failedCases = 0;
        int errorCases = 0;
        for (List<String> statuses : statusesByCase.values()) {
            if (statuses.contains("FAIL")) {
                failedCases++;
            } else if (statuses.contains("ERROR")) {
                errorCases++;
            } else if (!statuses.isEmpty() && statuses.stream().allMatch("PASS"::equals)) {
                passedCases++;
            }
        }

        return new RunSummary(
                run.getId(),
                run.getSuiteId(),
                suiteName,
                run.getStatus(),
                run.getTriggeredBy(),
                run.getContractVersion(),
                run.getSutBuild(),
                run.getSutCommit(),
                run.getTotalCases(),
                run.getCompletedCases(),
                gate,
                passed,
                failed,
                error,
                passedCases,
                failedCases,
                errorCases,
                List.copyOf(usedEngines),
                run.getCreatedAt(),
                run.getStartedAt(),
                run.getFinishedAt());
    }

    private AssertionResultView toAssertionView(AssertionResult assertion) {
        return new AssertionResultView(
                assertion.getId(),
                assertion.getRuleId(),
                assertion.getRuleType(),
                assertion.getTarget(),
                assertion.getSeverity(),
                assertion.getStatus(),
                readJson(assertion.getActualValue()),
                readJson(assertion.getEvidence()),
                assertion.getCreatedAt());
    }

    private Map<Long, String> caseIds(Long suiteId) {
        return cases.findBySuiteIdOrderByQueryIdAsc(suiteId).stream()
                .collect(Collectors.toMap(QueryCase::getId, QueryCase::getQueryId, (a, b) -> a));
    }

    private Map<Long, String> engineNames() {
        return engines.findAll().stream()
                .collect(Collectors.toMap(EngineProfile::getId, EngineProfile::getName, (a, b) -> a));
    }

    private static String normalizeTrigger(String trigger) {
        if (trigger == null || trigger.isBlank()) {
            return "MANUAL";
        }
        String normalized = trigger.trim().toUpperCase(Locale.ROOT);
        if (!TRIGGERS.contains(normalized)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST,
                    "trigger 只能是 MANUAL / CI / CONTRACT_CHANGE，收到：" + trigger);
        }
        return normalized;
    }

    private static String firstNonBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private String writeJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("运行摘要序列化失败", ex);
        }
    }

    private JsonNode readJson(String raw) {
        try {
            return json.readTree(raw);
        } catch (JsonProcessingException ex) {
            return json.nullNode();
        }
    }
}
