package com.example.datatrust.gate;

import com.example.datatrust.assertion.AssertionResult;
import com.example.datatrust.assertion.AssertionResultRepository;
import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.config.PackNotFoundException;
import com.example.datatrust.issue.Issue;
import com.example.datatrust.issue.IssueRepository;
import com.example.datatrust.issue.IssueStatus;
import com.example.datatrust.suite.QueryCase;
import com.example.datatrust.suite.QueryCaseRepository;
import com.example.datatrust.suite.TestResult;
import com.example.datatrust.suite.TestResultRepository;
import com.example.datatrust.suite.TestRun;
import com.example.datatrust.suite.TestRunRepository;
import com.example.datatrust.suite.TestSuite;
import com.example.datatrust.suite.TestSuiteRepository;
import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;
import com.example.datatrust.web.dto.GateView;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 把数据库里的运行证据装配成 {@link GateInput}，交给 {@link GateEvaluator} 判定，并落库。
 *
 * <p>一次运行只保留一行结论：重复评估会更新同一行，{@code decidedAt} 取最近一次判定时间。
 */
@Service
public class GateService {

    private final TestRunRepository runs;
    private final QueryCaseRepository cases;
    private final TestResultRepository results;
    private final AssertionResultRepository assertions;
    private final EngineProfileRepository engines;
    private final IssueRepository issues;
    private final GateResultRepository gates;
    private final TestSuiteRepository suites;
    private final GateEvaluator evaluator;
    private final GatePolicyLoader policies;
    private final ObjectMapper json;

    public GateService(
            TestRunRepository runs,
            QueryCaseRepository cases,
            TestResultRepository results,
            AssertionResultRepository assertions,
            EngineProfileRepository engines,
            IssueRepository issues,
            GateResultRepository gates,
            TestSuiteRepository suites,
            GateEvaluator evaluator,
            GatePolicyLoader policies,
            ObjectMapper json) {
        this.runs = runs;
        this.cases = cases;
        this.results = results;
        this.assertions = assertions;
        this.engines = engines;
        this.issues = issues;
        this.gates = gates;
        this.suites = suites;
        this.evaluator = evaluator;
        this.policies = policies;
        this.json = json;
    }

    @Transactional
    public GateView evaluate(long runId) {
        TestRun run = requireRun(runId);
        GatePolicyLoader.Loaded loaded = policyFor(run);
        GateOutcome outcome = evaluator.evaluate(input(run), loaded.policy());
        Map<String, Object> policySnapshot = policyMap(loaded);

        GateResult entity = gates.findTopByRunIdOrderByCreatedAtDesc(runId).orElseGet(GateResult::new);
        entity.setRunId(runId);
        entity.setDecision(outcome.decision().name());
        entity.setScore(outcome.score());
        entity.setLabel(outcome.label());
        entity.setPolicy(writeJson(policySnapshot));
        entity.setReasons(writeJson(outcome.reasons()));
        entity.setCreatedAt(Instant.now());
        gates.save(entity);

        return view(run, outcome.decision().name(), outcome.score(), outcome.label(),
                entity.getCreatedAt(), outcome.reasons(), policySnapshot);
    }

    @Transactional(readOnly = true)
    public Optional<GateView> latest(long runId) {
        TestRun run = requireRun(runId);
        return gates.findTopByRunIdOrderByCreatedAtDesc(runId).map(stored ->
                view(run, stored.getDecision(), stored.getScore(), stored.getLabel(),
                        stored.getCreatedAt(), readReasons(stored.getReasons()),
                        readPolicy(stored.getPolicy())));
    }

    // ------------------------------------------------------------------
    // 证据装配
    // ------------------------------------------------------------------

    private GateInput input(TestRun run) {
        Map<Long, QueryCase> caseById = cases.findBySuiteIdOrderByQueryIdAsc(run.getSuiteId()).stream()
                .collect(Collectors.toMap(QueryCase::getId, c -> c, (a, b) -> a));
        Map<Long, String> engineById = engines.findAll().stream()
                .collect(Collectors.toMap(EngineProfile::getId, EngineProfile::getName, (a, b) -> a));

        List<GateInput.CaseResult> caseResults = results.findByRunIdOrderByIdAsc(run.getId()).stream()
                .map(row -> {
                    QueryCase queryCase = caseById.get(row.getQueryCaseId());
                    String caseId = queryCase == null ? "?" : queryCase.getQueryId();
                    String severity = queryCase == null ? "HIGH" : queryCase.getSeverity();
                    return new GateInput.CaseResult(
                            row.getId(),
                            caseId,
                            engineById.getOrDefault(row.getEngineProfileId(), "?"),
                            row.getStatus(),
                            severity,
                            row.getEvidenceSource());
                })
                .toList();

        List<GateInput.AssertionView> assertionViews = assertions.findByRunId(run.getId()).stream()
                .map(assertion -> new GateInput.AssertionView(
                        assertion.getRuleId(),
                        assertion.getRuleType(),
                        assertion.getTarget(),
                        assertion.getSeverity(),
                        assertion.getStatus()))
                .toList();

        Set<String> accepted = issues.findAllByOrderByUpdatedAtDesc().stream()
                .filter(issue -> IssueStatus.ACCEPTED.name().equals(issue.getStatus()))
                .filter(issue -> issue.getContractVersion() == null
                        || issue.getContractVersion().equals(run.getContractVersion()))
                .map(issue -> issue.getCaseId() + "|" + issue.getEngine())
                .collect(Collectors.toCollection(LinkedHashSet::new));

        int expectedUnits = 0;
        for (QueryCase queryCase : caseById.values()) {
            expectedUnits += implementationCount(queryCase);
        }
        return new GateInput(run.getId(), run.getContractVersion(), expectedUnits,
                caseResults, assertionViews, accepted);
    }

    private GateView view(
            TestRun run,
            String decision,
            int score,
            String label,
            Instant decidedAt,
            List<GateReason> reasons,
            Map<String, Object> policy) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put(GateReason.BLOCKER, 0);
        counts.put(GateReason.WARNING, 0);
        reasons.forEach(reason -> counts.merge(reason.severity(), 1, Integer::sum));

        int conformanceTotal = 0;
        int conformancePassed = 0;
        int reliabilityTotal = 0;
        int reliabilityPassed = 0;
        for (TestResult row : results.findByRunIdOrderByIdAsc(run.getId())) {
            if ("RELIABILITY".equals(row.getLayer())) {
                reliabilityTotal++;
                if ("PASS".equals(row.getStatus())) {
                    reliabilityPassed++;
                }
            } else {
                conformanceTotal++;
                if ("PASS".equals(row.getStatus())) {
                    conformancePassed++;
                }
            }
        }
        List<AssertionResult> assertionRows = assertions.findByRunId(run.getId());
        reliabilityTotal += assertionRows.size();
        reliabilityPassed += (int) assertionRows.stream()
                .filter(a -> "PASS".equals(a.getStatus()))
                .count();

        return new GateView(
                run.getId(),
                decision,
                score,
                label,
                decidedAt,
                reasons,
                policy,
                counts,
                new GateView.LayerScore(conformancePassed, conformanceTotal),
                new GateView.LayerScore(reliabilityPassed, reliabilityTotal));
    }

    private TestRun requireRun(long runId) {
        return runs.findById(runId).orElseThrow(() ->
                new ApiException(ErrorCode.NOT_FOUND, "运行不存在：" + runId, Map.of("runId", runId)));
    }

    /**
     * 一个用例应产生的证据条数 = 实现项数。B03/B04 只有 Hive，其余通常三库各一份。
     * 解析失败时按 1 计，宁可少算也不把缺失的实现当成已覆盖。
     */
    private int implementationCount(QueryCase queryCase) {
        try {
            JsonNode definition = json.readTree(queryCase.getDefinition());
            JsonNode implementations = definition.path("implementations");
            return implementations.isArray() && !implementations.isEmpty()
                    ? implementations.size()
                    : 1;
        } catch (JsonProcessingException ex) {
            return 1;
        }
    }

    /**
     * 按本次运行所属套件的 pack 读取 {@code gate.yaml}；套件快照里没有 pack 或目录缺失时回落内置默认策略。
     * 文件存在但内容非法时由 {@link GatePolicyLoader} 抛出异常，不静默掩盖。
     */
    private GatePolicyLoader.Loaded policyFor(TestRun run) {
        try {
            return policies.load(packId(run.getSuiteId()));
        } catch (PackNotFoundException | IllegalArgumentException ex) {
            return new GatePolicyLoader.Loaded(GatePolicy.defaults(), GatePolicy.SOURCE_DEFAULTS);
        }
    }

    /** 从套件快照的 {@code source}（形如 {@code packs/movie-dw}）恢复 packId。 */
    private String packId(Long suiteId) {
        if (suiteId == null) {
            return null;
        }
        TestSuite suite = suites.findById(suiteId).orElse(null);
        if (suite == null) {
            return null;
        }
        try {
            JsonNode definition = json.readTree(suite.getDefinition());
            String source = definition.path("source").asText("");
            if (source.startsWith("packs/")) {
                String candidate = source.substring("packs/".length()).trim();
                if (!candidate.isEmpty() && !"null".equals(candidate)) {
                    return candidate;
                }
            }
        } catch (JsonProcessingException ignored) {
            // 快照损坏时按未指定 pack 处理，由 PackLocator 决定或回落默认策略。
        }
        return null;
    }

    private static Map<String, Object> policyMap(GatePolicyLoader.Loaded loaded) {
        GatePolicy policy = loaded.policy();
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("source", loaded.source());
        map.put("requireAllPass", policy.requireAllPass());
        map.put("blockOnCaseFailure", policy.blockOnCaseFailure());
        map.put("blockOnCriticalAssertion", policy.blockOnCriticalAssertion());
        map.put("blockOnCoreQueryFailure", policy.blockOnCoreQueryFailure());
        map.put("warnOnAcceptedOnly", policy.warnOnAcceptedOnly());
        map.put("warnOnFixtureOnly", policy.warnOnFixtureOnly());
        map.put("warnPerformanceRegression", policy.warnPerformanceRegression());
        map.put("ignoreSeverity", policy.ignoreSeverity());
        map.put("exitCodes", policy.exitCodes());
        return map;
    }

    private Map<String, Object> readPolicy(String raw) {
        if (raw == null || raw.isBlank()) {
            return Map.of();
        }
        try {
            return json.readValue(raw, new TypeReference<LinkedHashMap<String, Object>>() { });
        } catch (JsonProcessingException ex) {
            return Map.of();
        }
    }

    private String writeJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Gate 结论序列化失败", ex);
        }
    }

    private List<GateReason> readReasons(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            return json.readValue(raw, new TypeReference<List<GateReason>>() { });
        } catch (JsonProcessingException ex) {
            return new ArrayList<>();
        }
    }
}
