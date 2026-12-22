package com.example.datatrust.suite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.datatrust.assertion.AssertionResultRepository;
import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.gate.GateResultRepository;
import com.example.datatrust.web.dto.RunSummary;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RunServiceSummaryTest {

    @Test
    void keepsImplementationAndCaseCountsOnSeparateDenominators() {
        var runs = mock(TestRunRepository.class);
        var suites = mock(TestSuiteRepository.class);
        var cases = mock(QueryCaseRepository.class);
        var results = mock(TestResultRepository.class);
        var engines = mock(EngineProfileRepository.class);
        var assertions = mock(AssertionResultRepository.class);
        var gates = mock(GateResultRepository.class);
        var orchestrator = mock(RunOrchestrator.class);
        var composer = mock(CaseDiffComposer.class);
        var service = new RunService(
                runs, suites, cases, results, engines, assertions, gates, orchestrator, composer, new ObjectMapper());

        TestRun run = new TestRun();
        run.setId(14L);
        run.setSuiteId(1L);
        run.setStatus("SUCCESS");
        run.setTotalCases(4);
        run.setCompletedCases(4);
        run.setCreatedAt(Instant.parse("2026-12-22T10:00:00Z"));
        when(runs.findById(14L)).thenReturn(Optional.of(run));
        when(suites.findById(1L)).thenReturn(Optional.empty());
        when(gates.findTopByRunIdOrderByCreatedAtDesc(14L)).thenReturn(Optional.empty());

        EngineProfile postgres = new EngineProfile();
        postgres.setId(7L);
        postgres.setName("postgres");
        when(engines.findAll()).thenReturn(List.of(postgres));

        when(results.findByRunIdOrderByIdAsc(14L)).thenReturn(List.of(
                row(10L, "PASS"),
                row(10L, "PASS"),
                row(11L, "PASS"),
                row(11L, "FAIL"),
                row(12L, "ERROR"),
                row(12L, "PASS"),
                row(13L, "FAIL"),
                row(13L, "ERROR")));

        RunSummary summary = service.summary(14L);

        // 8 个实现项结果：4 PASS / 2 FAIL / 2 ERROR
        assertThat(summary.passed()).isEqualTo(4);
        assertThat(summary.failed()).isEqualTo(2);
        assertThat(summary.error()).isEqualTo(2);
        // 4 条用例：1 条全部通过 / 2 条含失败 / 1 条仅错误（FAIL 优先于 ERROR）
        assertThat(summary.passedCases()).isEqualTo(1);
        assertThat(summary.failedCases()).isEqualTo(2);
        assertThat(summary.errorCases()).isEqualTo(1);
        assertThat(summary.totalCases()).isEqualTo(4);
        assertThat(summary.engines()).containsExactly("postgres");
    }

    private static TestResult row(long caseId, String status) {
        TestResult row = new TestResult();
        row.setRunId(14L);
        row.setQueryCaseId(caseId);
        row.setEngineProfileId(7L);
        row.setStatus(status);
        return row;
    }
}
