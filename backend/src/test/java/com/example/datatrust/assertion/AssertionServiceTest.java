package com.example.datatrust.assertion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.datatrust.suite.TestRun;
import com.example.datatrust.suite.TestRunRepository;
import com.example.datatrust.suite.TestSuite;
import com.example.datatrust.suite.TestSuiteRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AssertionServiceTest {

    private final TestRunRepository runs = mock(TestRunRepository.class);
    private final TestSuiteRepository suites = mock(TestSuiteRepository.class);
    private final RulePackLoader loader = mock(RulePackLoader.class);
    private final AssertionExecutor executor = mock(AssertionExecutor.class);
    private final AssertionResultRepository results = mock(AssertionResultRepository.class);
    private final ObjectMapper json = new ObjectMapper();
    private AssertionService service;

    @BeforeEach
    void setUp() {
        service = new AssertionService(runs, suites, loader, executor, results, json);
    }

    @Test
    void upsertsByRunAndRuleOverwritesExistingAndDeletesStaleRules() throws Exception {
        TestRun run = new TestRun();
        run.setId(7L);
        run.setSuiteId(3L);
        when(runs.findById(7L)).thenReturn(Optional.of(run));
        TestSuite suite = new TestSuite();
        suite.setId(3L);
        suite.setName("movie-dw");
        suite.setDefinition("{\"source\":\"packs/movie-dw\"}");
        when(suites.findById(3L)).thenReturn(Optional.of(suite));

        Rule uniqueness = new Rule("PK_product_asin", RuleType.UNIQUENESS, "product",
                new Rule.Params(List.of("asin"), null, null, null, null, null, null, null), "CRITICAL");
        Rule nullRate = new Rule("null_entity_year", RuleType.NULL_RATE, "entity.year",
                new Rule.Params(null, null, null, null, new BigDecimal("0.65"), null, null, null), "MEDIUM");
        when(loader.load("movie-dw")).thenReturn(List.of(uniqueness, nullRate));

        Map<String, Object> actual = new LinkedHashMap<>();
        actual.put("violations", 0L);
        actual.put("value", 0L);
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("scope", "sample");
        evidence.put("sampleSize", 10228);
        evidence.put("threshold", "violations = 0");
        evidence.put("query", "SELECT count(*) AS total, 0 AS observed FROM product");
        when(executor.execute(List.of(uniqueness, nullRate))).thenReturn(List.of(
                new AssertionExecutor.RuleOutcome(uniqueness, "PASS", 10228, 0, "violations",
                        "violations = 0", actual, evidence),
                new AssertionExecutor.RuleOutcome(nullRate, "PASS", 5000, 0, "nulls",
                        "≤ 65.00%", Map.of("value", "0.00%", "nulls", 0L, "rate", BigDecimal.ZERO),
                        new LinkedHashMap<>(Map.of("scope", "sample", "threshold", "≤ 65.00%")))));

        AssertionResult existing = new AssertionResult();
        existing.setId(11L);
        existing.setRunId(7L);
        existing.setRuleId("PK_product_asin");
        existing.setStatus("FAIL");
        AssertionResult stale = new AssertionResult();
        stale.setId(12L);
        stale.setRunId(7L);
        stale.setRuleId("removed_rule");
        when(results.findByRunIdOrderByIdAsc(7L)).thenReturn(List.of(existing, stale));
        when(results.save(any(AssertionResult.class))).thenAnswer(call -> call.getArgument(0));

        var saved = service.runForRun(7L);

        assertThat(saved).hasSize(2);
        verify(results).save(existing);
        assertThat(existing.getId()).isEqualTo(11L);
        assertThat(existing.getRunId()).isEqualTo(7L);
        assertThat(existing.getRuleId()).isEqualTo("PK_product_asin");
        assertThat(existing.getRuleType()).isEqualTo("UNIQUENESS");
        assertThat(existing.getTarget()).isEqualTo("product");
        assertThat(existing.getSeverity()).isEqualTo("CRITICAL");
        assertThat(existing.getStatus()).isEqualTo("PASS");
        assertThat(json.readTree(existing.getActualValue()).path("violations").asInt()).isZero();
        var storedEvidence = json.readTree(existing.getEvidence());
        assertThat(storedEvidence.path("scope").asText()).isEqualTo("sample");
        assertThat(storedEvidence.path("source").asText()).isEqualTo("packs/movie-dw/rules.yaml");
        assertThat(storedEvidence.path("sampleSize").asInt()).isEqualTo(10228);

        ArgumentCaptor<AssertionResult> savedRows = ArgumentCaptor.forClass(AssertionResult.class);
        verify(results, org.mockito.Mockito.times(2)).save(savedRows.capture());
        assertThat(savedRows.getAllValues().get(0)).isSameAs(existing);
        AssertionResult fresh = savedRows.getAllValues().get(1);
        assertThat(fresh.getRunId()).isEqualTo(7L);
        assertThat(fresh.getRuleId()).isEqualTo("null_entity_year");
        assertThat(fresh.getRuleType()).isEqualTo("NULL_RATE");
        assertThat(fresh.getStatus()).isEqualTo("PASS");
        assertThat(json.readTree(fresh.getEvidence()).path("source").asText())
                .isEqualTo("packs/movie-dw/rules.yaml");

        verify(results).delete(stale);
    }

    @Test
    void malformedRulesFileDoesNotBreakRunFinish() {
        TestRun run = new TestRun();
        run.setId(8L);
        run.setSuiteId(4L);
        when(runs.findById(8L)).thenReturn(Optional.of(run));
        TestSuite suite = new TestSuite();
        suite.setId(4L);
        suite.setName("movie-dw");
        suite.setDefinition("{}");
        when(suites.findById(4L)).thenReturn(Optional.of(suite));
        when(loader.load("movie-dw")).thenThrow(new IllegalStateException("rules.yaml 缺少 rules 数组"));
        AssertionResult previous = new AssertionResult();
        previous.setId(21L);
        when(results.findByRunIdOrderByIdAsc(8L)).thenReturn(List.of(previous));

        assertThat(service.runForRun(8L)).containsExactly(previous);
        verify(executor, never()).execute(any());
        verify(results, never()).save(any());
    }

    @Test
    void unknownRunOrSuiteIsANoOp() {
        when(runs.findById(99L)).thenReturn(Optional.empty());
        assertThat(service.runForRun(99L)).isEmpty();
        verify(loader, never()).load(any());

        TestRun run = new TestRun();
        run.setId(10L);
        run.setSuiteId(404L);
        when(runs.findById(10L)).thenReturn(Optional.of(run));
        when(suites.findById(404L)).thenReturn(Optional.empty());
        assertThat(service.runForRun(10L)).isEmpty();
        verify(loader, never()).load(any());
    }
}
