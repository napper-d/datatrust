package com.example.datatrust.assertion;

import com.example.datatrust.suite.TestRun;
import com.example.datatrust.suite.TestRunRepository;
import com.example.datatrust.suite.TestSuite;
import com.example.datatrust.suite.TestSuiteRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 运行收尾时的断言入口：按套件所属 pack 的 {@code rules.yaml} 执行全部规则，
 * 按 {@code (run_id, rule_id)} 覆盖写入 {@code assertion_result}。
 *
 * <p>每条规则一次运行只保留一行，重跑覆盖同一行，不追加历史；
 * 规则文件里删掉的旧规则会从该运行的结果里清理掉。
 */
@Service
public class AssertionService {

    private static final Logger log = LoggerFactory.getLogger(AssertionService.class);

    private final TestRunRepository runs;
    private final TestSuiteRepository suites;
    private final RulePackLoader loader;
    private final AssertionExecutor executor;
    private final AssertionResultRepository results;
    private final ObjectMapper json;

    public AssertionService(
            TestRunRepository runs,
            TestSuiteRepository suites,
            RulePackLoader loader,
            AssertionExecutor executor,
            AssertionResultRepository results,
            ObjectMapper json) {
        this.runs = runs;
        this.suites = suites;
        this.loader = loader;
        this.executor = executor;
        this.results = results;
        this.json = json;
    }

    @Transactional
    public List<AssertionResult> runForRun(long runId) {
        TestRun run = runs.findById(runId).orElse(null);
        if (run == null) {
            return List.of();
        }
        TestSuite suite = suites.findById(run.getSuiteId()).orElse(null);
        if (suite == null) {
            return List.of();
        }
        String packId = packId(suite);
        List<Rule> rules;
        try {
            rules = loader.load(packId);
        } catch (RuntimeException failure) {
            // 规则文件写坏时不让整次运行收尾失败：记录日志，保留已有结果，Gate 仍会评估。
            log.warn("运行 {} 的断言规则加载失败（pack={}）：{}", runId, packId, failure.getMessage());
            return results.findByRunIdOrderByIdAsc(runId);
        }
        if (rules.isEmpty()) {
            return results.findByRunIdOrderByIdAsc(runId);
        }

        List<AssertionExecutor.RuleOutcome> outcomes = executor.execute(rules);
        Map<String, AssertionResult> existing = new LinkedHashMap<>();
        for (AssertionResult row : results.findByRunIdOrderByIdAsc(runId)) {
            existing.put(row.getRuleId(), row);
        }

        String source = "packs/" + packId + "/rules.yaml";
        Instant now = Instant.now();
        List<AssertionResult> saved = new ArrayList<>(outcomes.size());
        Set<String> seen = new LinkedHashSet<>();
        for (AssertionExecutor.RuleOutcome outcome : outcomes) {
            Rule rule = outcome.rule();
            seen.add(rule.id());
            AssertionResult row = existing.get(rule.id());
            if (row == null) {
                row = new AssertionResult();
                row.setRunId(runId);
                row.setRuleId(rule.id());
            }
            row.setRuleType(rule.type().name());
            row.setTarget(rule.target());
            row.setSeverity(rule.severity());
            row.setStatus(outcome.status());
            row.setActualValue(writeJson(outcome.actualValue()));
            Map<String, Object> evidence = new LinkedHashMap<>(outcome.evidence());
            evidence.putIfAbsent("scope", "sample");
            evidence.put("source", source);
            row.setEvidence(writeJson(evidence));
            row.setCreatedAt(now);
            saved.add(results.save(row));
        }
        existing.values().stream()
                .filter(row -> row.getId() != null && !seen.contains(row.getRuleId()))
                .forEach(results::delete);
        return saved;
    }

    private String packId(TestSuite suite) {
        try {
            JsonNode definition = json.readTree(suite.getDefinition());
            String source = definition.path("source").asText("");
            if (source.startsWith("packs/")) {
                String id = source.substring("packs/".length());
                if (!id.isBlank() && !id.contains("/")) {
                    return id;
                }
            }
        } catch (JsonProcessingException ignored) {
            // 快照损坏时回落到套件名。
        }
        return suite.getName();
    }

    private String writeJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("断言结果序列化失败", ex);
        }
    }
}
