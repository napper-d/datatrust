package com.example.datatrust.gate;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Gate 判定口径与策略开关。纯逻辑，不启动 Spring、不连数据库。
 */
class GateEvaluatorTest {

    private final GateEvaluator evaluator = new GateEvaluator();

    @Test
    void passesWhenEveryCasePasses() {
        GateInput input = input(2,
                List.of(caseResult(1, "B01", "postgres", "PASS", "LIVE"),
                        caseResult(2, "B02", "postgres", "PASS", "LIVE")),
                List.of(), Set.of());

        GateOutcome outcome = evaluator.evaluate(input, GatePolicy.defaults());

        assertThat(outcome.decision()).isEqualTo(GateDecision.PASS);
        assertThat(outcome.score()).isEqualTo(100);
        assertThat(outcome.reasons()).isEmpty();
    }

    @Test
    void blocksOnAnyUnwaivedFailure() {
        GateOutcome outcome = evaluator.evaluate(input(1,
                List.of(caseResult(1, "B05", "postgres", "FAIL", "LIVE")),
                List.of(), Set.of()), GatePolicy.defaults());

        assertThat(outcome.decision()).isEqualTo(GateDecision.BLOCK);
        assertThat(outcome.reasons()).extracting(GateReason::code).contains("CASE_FAILED");
    }

    @Test
    void distinguishesExecutionErrorFromResultMismatch() {
        GateOutcome outcome = evaluator.evaluate(input(1,
                List.of(caseResult(1, "B05", "hive", "ERROR", "LIVE")),
                List.of(), Set.of()), GatePolicy.defaults());

        assertThat(outcome.decision()).isEqualTo(GateDecision.BLOCK);
        assertThat(outcome.reasons()).extracting(GateReason::code).contains("CASE_ERROR");
    }

    @Test
    void acceptedExemptionDowngradesToWarn() {
        GateOutcome outcome = evaluator.evaluate(input(1,
                List.of(caseResult(1, "B05", "neo4j", "FAIL", "LIVE")),
                List.of(), Set.of("B05|neo4j")), GatePolicy.defaults());

        assertThat(outcome.decision()).isEqualTo(GateDecision.WARN);
        assertThat(outcome.reasons()).extracting(GateReason::code).contains("ACCEPTED_EXEMPTION");
    }

    @Test
    void blocksWhenSomeCasesHaveNoResult() {
        GateOutcome outcome = evaluator.evaluate(input(3,
                List.of(caseResult(1, "B01", "postgres", "PASS", "LIVE")),
                List.of(), Set.of()), GatePolicy.defaults());

        assertThat(outcome.decision()).isEqualTo(GateDecision.BLOCK);
        assertThat(outcome.reasons()).extracting(GateReason::code).contains("CASE_NOT_EXECUTED");
    }

    @Test
    void blocksOnSyntheticEvidence() {
        GateOutcome outcome = evaluator.evaluate(input(1,
                List.of(caseResult(1, "B01", "postgres", "PASS", "SYNTHETIC")),
                List.of(), Set.of()), GatePolicy.defaults());

        assertThat(outcome.decision()).isEqualTo(GateDecision.BLOCK);
        assertThat(outcome.reasons()).extracting(GateReason::code).contains("EVIDENCE_SYNTHETIC");
    }

    @Test
    void recordedEvidenceOnlyWarns() {
        GateOutcome outcome = evaluator.evaluate(input(1,
                List.of(caseResult(1, "B01", "hive", "PASS", "RECORDED")),
                List.of(), Set.of()), GatePolicy.defaults());

        assertThat(outcome.decision()).isEqualTo(GateDecision.WARN);
        assertThat(outcome.reasons()).extracting(GateReason::code).contains("EVIDENCE_RECORDED");
    }

    @Test
    void criticalAssertionFailureBlocks() {
        GateOutcome outcome = evaluator.evaluate(input(1,
                List.of(caseResult(1, "B01", "postgres", "PASS", "LIVE")),
                List.of(assertion("D-01", "CRITICAL", "FAIL")), Set.of()), GatePolicy.defaults());

        assertThat(outcome.decision()).isEqualTo(GateDecision.BLOCK);
        assertThat(outcome.reasons()).extracting(GateReason::code).contains("ASSERTION_CRITICAL_FAILED");
    }

    @Test
    void nonCriticalAssertionFailureOnlyWarns() {
        GateOutcome outcome = evaluator.evaluate(input(1,
                List.of(caseResult(1, "B01", "postgres", "PASS", "LIVE")),
                List.of(assertion("D-03", "MEDIUM", "FAIL")), Set.of()), GatePolicy.defaults());

        assertThat(outcome.decision()).isEqualTo(GateDecision.WARN);
        assertThat(outcome.reasons()).extracting(GateReason::code).contains("ASSERTION_FAILED");
    }

    @Test
    void skippedResultDoesNotCountAsEvidence() {
        GateOutcome outcome = evaluator.evaluate(input(2,
                List.of(caseResult(1, "B01", "postgres", "PASS", "LIVE"),
                        caseResult(2, "B02", "hive", "SKIPPED", "LIVE")),
                List.of(), Set.of()), GatePolicy.defaults());

        assertThat(outcome.decision()).isEqualTo(GateDecision.BLOCK);
        assertThat(outcome.reasons()).extracting(GateReason::code).contains("CASE_NOT_EXECUTED");
    }

    @Test
    void blocksWhenTheSuiteHasNoCases() {
        GateOutcome outcome = evaluator.evaluate(input(0, List.of(), List.of(), Set.of()),
                GatePolicy.defaults());

        assertThat(outcome.decision()).isEqualTo(GateDecision.BLOCK);
        assertThat(outcome.reasons()).extracting(GateReason::code).contains("NO_EVIDENCE");
    }

    // ------------------------------------------------------------------
    // 策略开关：默认值以外，gate.yaml 改开关应当真正改变判定
    // ------------------------------------------------------------------

    @Test
    void requireAllPassFalseDoesNotBlockOnMissingCases() {
        GatePolicy policy = policy(false, true, true, true, true, List.of("LOW"));

        GateOutcome outcome = evaluator.evaluate(input(3,
                List.of(caseResult(1, "B01", "postgres", "PASS", "LIVE")),
                List.of(), Set.of()), policy);

        assertThat(outcome.decision()).isEqualTo(GateDecision.PASS);
        assertThat(outcome.reasons()).isEmpty();
    }

    @Test
    void blockOnCaseFailureFalseDowngradesFailureToWarn() {
        GatePolicy policy = policy(true, false, true, true, true, List.of("LOW"));

        GateOutcome outcome = evaluator.evaluate(input(1,
                List.of(caseResult(1, "B05", "postgres", "FAIL", "LIVE")),
                List.of(), Set.of()), policy);

        assertThat(outcome.decision()).isEqualTo(GateDecision.WARN);
        assertThat(outcome.reasons()).singleElement().satisfies(reason -> {
            assertThat(reason.code()).isEqualTo("CASE_FAILED");
            assertThat(reason.severity()).isEqualTo(GateReason.WARNING);
        });
    }

    @Test
    void blockOnCriticalAssertionFalseDowngradesCriticalFailureToWarn() {
        GatePolicy policy = policy(true, true, false, true, true, List.of("LOW"));

        GateOutcome outcome = evaluator.evaluate(input(1,
                List.of(caseResult(1, "B01", "postgres", "PASS", "LIVE")),
                List.of(assertion("D-01", "CRITICAL", "FAIL")), Set.of()), policy);

        assertThat(outcome.decision()).isEqualTo(GateDecision.WARN);
        assertThat(outcome.reasons()).singleElement().satisfies(reason -> {
            assertThat(reason.code()).isEqualTo("ASSERTION_CRITICAL_FAILED");
            assertThat(reason.severity()).isEqualTo(GateReason.WARNING);
        });
    }

    @Test
    void warnOnAcceptedOnlyFalseTreatsAcceptedExemptionAsPass() {
        GatePolicy policy = policy(true, true, true, false, true, List.of("LOW"));

        GateOutcome outcome = evaluator.evaluate(input(1,
                List.of(caseResult(1, "B05", "neo4j", "FAIL", "LIVE")),
                List.of(), Set.of("B05|neo4j")), policy);

        assertThat(outcome.decision()).isEqualTo(GateDecision.PASS);
        assertThat(outcome.reasons()).isEmpty();
    }

    @Test
    void warnOnFixtureOnlyFalseIgnoresRecordedEvidence() {
        GatePolicy policy = policy(true, true, true, true, false, List.of("LOW"));

        GateOutcome outcome = evaluator.evaluate(input(1,
                List.of(caseResult(1, "B01", "hive", "PASS", "RECORDED")),
                List.of(), Set.of()), policy);

        assertThat(outcome.decision()).isEqualTo(GateDecision.PASS);
        assertThat(outcome.reasons()).isEmpty();
    }

    @Test
    void ignoreSeveritySkipsListedAssertionFailures() {
        GatePolicy policy = policy(true, true, true, true, true, List.of("LOW"));

        GateOutcome outcome = evaluator.evaluate(input(1,
                List.of(caseResult(1, "B01", "postgres", "PASS", "LIVE")),
                List.of(assertion("D-09", "LOW", "FAIL")), Set.of()), policy);

        assertThat(outcome.decision()).isEqualTo(GateDecision.PASS);
        assertThat(outcome.reasons()).isEmpty();
    }

    @Test
    void ignoreSeverityDoesNotSkipHigherSeverities() {
        GatePolicy policy = policy(true, true, true, true, true, List.of("LOW"));

        GateOutcome outcome = evaluator.evaluate(input(1,
                List.of(caseResult(1, "B01", "postgres", "PASS", "LIVE")),
                List.of(assertion("D-02", "HIGH", "FAIL")), Set.of()), policy);

        assertThat(outcome.decision()).isEqualTo(GateDecision.WARN);
        assertThat(outcome.reasons()).extracting(GateReason::code).contains("ASSERTION_FAILED");
    }

    @Test
    void syntheticEvidenceStillBlocksWhenEverySwitchIsOff() {
        GatePolicy policy = policy(false, false, false, false, false,
                List.of("CRITICAL", "HIGH", "MEDIUM", "LOW"));

        GateOutcome outcome = evaluator.evaluate(input(1,
                List.of(caseResult(1, "B01", "postgres", "PASS", "SYNTHETIC")),
                List.of(), Set.of()), policy);

        assertThat(outcome.decision()).isEqualTo(GateDecision.BLOCK);
        assertThat(outcome.reasons()).extracting(GateReason::code).contains("EVIDENCE_SYNTHETIC");
    }

    @Test
    void emptySuiteStillBlocksWhenRequireAllPassIsOff() {
        GatePolicy policy = policy(false, true, true, true, true, List.of("LOW"));

        GateOutcome outcome = evaluator.evaluate(input(0, List.of(), List.of(), Set.of()), policy);

        assertThat(outcome.decision()).isEqualTo(GateDecision.BLOCK);
        assertThat(outcome.reasons()).extracting(GateReason::code).contains("NO_EVIDENCE");
    }

    private static GatePolicy policy(
            boolean requireAllPass,
            boolean blockOnCaseFailure,
            boolean blockOnCriticalAssertion,
            boolean warnOnAcceptedOnly,
            boolean warnOnFixtureOnly,
            List<String> ignoreSeverity) {
        return new GatePolicy(
                requireAllPass,
                blockOnCaseFailure,
                blockOnCriticalAssertion,
                true,
                warnOnAcceptedOnly,
                warnOnFixtureOnly,
                0.20,
                ignoreSeverity,
                Map.of("PASS", 0, "WARN", 0, "BLOCK", 1));
    }

    private static GateInput input(
            int totalCases,
            List<GateInput.CaseResult> results,
            List<GateInput.AssertionView> assertions,
            Set<String> accepted) {
        return new GateInput(1L, "v1", totalCases, results, assertions, accepted);
    }

    private static GateInput.CaseResult caseResult(
            long id, String caseId, String engine, String status, String source) {
        return new GateInput.CaseResult(id, caseId, engine, status, "HIGH", source);
    }

    private static GateInput.AssertionView assertion(String ruleId, String severity, String status) {
        return new GateInput.AssertionView(ruleId, "DATA_ASSERTION", "target", severity, status);
    }
}
