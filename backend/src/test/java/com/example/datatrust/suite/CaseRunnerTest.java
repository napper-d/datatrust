package com.example.datatrust.suite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.compare.ComparisonEngine;
import com.example.datatrust.compare.ComparisonEngineImpl;
import com.example.datatrust.compare.ComparisonOutcome;
import com.example.datatrust.compare.Diff;
import com.example.datatrust.compare.FieldDiff;
import com.example.datatrust.compare.RowDiff;
import com.example.datatrust.config.PackLocator;
import com.example.datatrust.config.PackProperties;
import com.example.datatrust.executor.fixture.FixtureMissingException;
import com.example.datatrust.executor.spi.EngineType;
import com.example.datatrust.executor.spi.QueryExecutionException;
import com.example.datatrust.executor.spi.QueryExecutor;
import com.example.datatrust.executor.spi.QueryResult;
import com.example.datatrust.testsupport.FakeQueryExecutor;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 单条「用例 × 引擎」执行：成功、不一致、缺文件、缺执行器、缺比较引擎、回放证据。
 *
 * <p>全部用替身，不连数据库、不需要 Docker。
 */
class CaseRunnerTest {

    @TempDir
    Path root;

    private final ObjectMapper json = new ObjectMapper();
    private TestRun run;
    private TestSuite suite;
    private QueryCase queryCase;
    private TestResultRepository results;
    private ResultRecorder recorder;
    private CasePlanner planner;

    @BeforeEach
    void setUp() throws IOException {
        Path pack = root.resolve("movie-dw");
        Files.createDirectories(pack.resolve("queries/postgres"));
        Files.createDirectories(pack.resolve("golden"));
        Files.writeString(pack.resolve("suite.yaml"), "suite:\n  id: movie-dw\n");
        Files.writeString(pack.resolve("queries/postgres/B01.sql"), "select 1 as year, 2 as entity_count");
        Files.writeString(pack.resolve("golden/B01.json"), """
                {"caseId":"B01","goldenVersion":"20261202-sample",
                 "columns":["year","entity_count"],"rows":[[1900,1]]}
                """);

        run = new TestRun();
        run.setId(1L);
        run.setSuiteId(2L);

        suite = new TestSuite();
        suite.setId(2L);
        suite.setName("movie-dw");
        suite.setDefinition("{\"source\":\"packs/movie-dw\",\"defaults\":{\"tolerance\":1e-6}}");

        queryCase = new QueryCase();
        queryCase.setId(7L);
        queryCase.setSuiteId(2L);
        queryCase.setQueryId("B01");
        queryCase.setDefinition("""
                {"params":{},"output":["year","entity_count"],"golden":"golden/B01.json",
                 "implementations":[{"engine":"postgres","language":"SQL",
                                     "file":"queries/postgres/B01.sql"}]}
                """);

        EngineProfileRepository engines = mock(EngineProfileRepository.class);
        EngineProfile profile = new EngineProfile();
        profile.setId(5L);
        profile.setName("postgres");
        profile.setConfig("{}");
        when(engines.findByName("postgres")).thenReturn(Optional.of(profile));

        results = mock(TestResultRepository.class);
        when(results.findByRunIdAndQueryCaseIdAndEngineProfileId(anyLong(), anyLong(), anyLong()))
                .thenReturn(Optional.empty());
        when(results.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        planner = new CasePlanner(new PackLocator(new PackProperties(root.toString())), engines, json);
        recorder = new ResultRecorder(results, engines, json);
    }

    private CaseRunner runner(List<QueryExecutor> executors, ComparisonEngine comparison) {
        ObjectProvider<ComparisonEngine> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(comparison);
        return new CaseRunner(runs(), suites(), cases(), planner, recorder, executors, provider);
    }

    private TestRunRepository runs() {
        TestRunRepository repository = mock(TestRunRepository.class);
        when(repository.findById(1L)).thenReturn(Optional.of(run));
        return repository;
    }

    private TestSuiteRepository suites() {
        TestSuiteRepository repository = mock(TestSuiteRepository.class);
        when(repository.findById(2L)).thenReturn(Optional.of(suite));
        return repository;
    }

    private QueryCaseRepository cases() {
        QueryCaseRepository repository = mock(QueryCaseRepository.class);
        when(repository.findBySuiteIdAndQueryId(2L, "B01")).thenReturn(Optional.of(queryCase));
        return repository;
    }

    private static List<QueryExecutor> executors(QueryExecutor... items) {
        return List.of(items);
    }

    private static ComparisonEngine alwaysPass() {
        return input -> new ComparisonOutcome(true, "hash-ok", new Diff(List.of(), List.of(), List.of(), 1, 1), 1L);
    }

    private static QueryResult goldenRows() {
        return new QueryResult(List.of("year", "entity_count"), List.of(List.of(1900, 1)), 12L, false);
    }

    private TestResult captured() {
        ArgumentCaptor<TestResult> captor = ArgumentCaptor.forClass(TestResult.class);
        verify(results).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void realComparatorUsesContractKeysAfterColumnAlignment() throws IOException {
        queryCase.setDefinition(queryCase.getDefinition().replace("\"params\":{}", "\"key\":[\"year\"]"));
        Files.writeString(root.resolve("movie-dw/golden/B01.json"), """
                {"caseId":"B01","goldenVersion":"20261202-sample",
                 "columns":["year","entity_count"],"rows":[[2000,120],[2001,150],[2002,71]]}
                """);
        var result = new QueryResult(List.of("entity_count", "year"),
                List.of(List.of(148, 2001), List.of(120, 2000)), 2L, false);
        var outcome = runner(executors(new FakeQueryExecutor(EngineType.POSTGRES).respond("B01", result)),
                new ComparisonEngineImpl()).run(1L, "B01", "postgres");
        assertThat(outcome.status()).isEqualTo("FAIL");
        var saved = captured();
        assertThat(saved.getActual()).isEqualTo("[[2001,148],[2000,120]]");
        var diff = json.readTree(saved.getDiff());
        assertThat(diff.at("/mismatched/0/column").asText()).isEqualTo("entity_count");
        assertThat(diff.at("/mismatched/0/expected").asInt()).isEqualTo(150);
        assertThat(diff.at("/mismatched/0/actual").asInt()).isEqualTo(148);
        assertThat(diff.at("/missing/1/row/0").asInt()).isEqualTo(2002);
    }

    @Test
    void rejectsReorderedColumnsInStrictMode() {
        suite.setDefinition("{\"source\":\"packs/movie-dw\",\"defaults\":{\"mapByColumnName\":false}}");
        var result = new QueryResult(List.of("entity_count", "year"), List.of(List.of(1, 1900)), 1L, false);
        var outcome = runner(executors(new FakeQueryExecutor(EngineType.POSTGRES).respond("B01", result)),
                new ComparisonEngineImpl()).run(1L, "B01", "postgres");
        assertThat(outcome.status()).isEqualTo("ERROR");
    }

    @Test
    void writesPassEvidenceWithEveryRequiredField() {
        CaseOutcome outcome = runner(executors(new FakeQueryExecutor(EngineType.POSTGRES).respond("B01", goldenRows())),
                alwaysPass()).run(1L, "B01", "postgres");

        assertThat(outcome.status()).isEqualTo("PASS");
        TestResult saved = captured();
        assertThat(saved.getStatus()).isEqualTo("PASS");
        assertThat(saved.getLayer()).isEqualTo("CONFORMANCE");
        assertThat(saved.getGoldenVersion()).isEqualTo("20261202-sample");
        assertThat(saved.getRowCount()).isEqualTo(1);
        assertThat(saved.getElapsedMs()).isEqualTo(12L);
        assertThat(saved.getResultHash()).isEqualTo("hash-ok");
        assertThat(saved.getEvidenceSource()).isEqualTo("LIVE");
        assertThat(saved.getDiff()).isNull();
        assertThat(saved.getActual()).isEqualTo("[[1900,1]]");
    }

    @Test
    void writesFailWithLocatableDiff() {
        ComparisonEngine mismatch = input -> new ComparisonOutcome(false, "hash-bad",
                new Diff(List.of(new RowDiff(List.of(1901, 2), 1)), List.of(),
                        List.of(new FieldDiff(0, "entity_count", 1, 2)), 1, 1), 1L);

        CaseOutcome outcome = runner(executors(new FakeQueryExecutor(EngineType.POSTGRES).respond("B01", goldenRows())),
                mismatch).run(1L, "B01", "postgres");

        assertThat(outcome.status()).isEqualTo("FAIL");
        TestResult saved = captured();
        assertThat(saved.getStatus()).isEqualTo("FAIL");
        assertThat(saved.getDiff()).contains("\"mismatched\"").contains("entity_count");
    }

    @Test
    void propagatesRecordedEvidence() {
        QueryResult recorded = new QueryResult(
                List.of("year", "entity_count"), List.of(List.of(1900, 1)), 1L, false, "RECORDED");

        runner(executors(new FakeQueryExecutor(EngineType.POSTGRES).respond("B01", recorded)), alwaysPass())
                .run(1L, "B01", "postgres");

        assertThat(captured().getEvidenceSource()).isEqualTo("RECORDED");
    }

    @Test
    void recordsErrorWhenTheImplementationFileIsMissing() throws IOException {
        Files.delete(root.resolve("movie-dw/queries/postgres/B01.sql"));

        CaseOutcome outcome = runner(executors(new FakeQueryExecutor(EngineType.POSTGRES)), alwaysPass())
                .run(1L, "B01", "postgres");

        assertThat(outcome.status()).isEqualTo("ERROR");
        TestResult saved = captured();
        assertThat(saved.getStatus()).isEqualTo("ERROR");
        assertThat(saved.getErrorMessage()).contains("B01.sql");
    }

    @Test
    void recordsErrorWhenNoExecutorIsRegistered() {
        CaseOutcome outcome = runner(executors(), alwaysPass()).run(1L, "B01", "postgres");

        assertThat(outcome.status()).isEqualTo("ERROR");
        assertThat(captured().getErrorMessage()).contains("postgres 执行器");
    }

    @Test
    void recordsErrorWhenExecutionFails() {
        FakeQueryExecutor failing = new FakeQueryExecutor(EngineType.POSTGRES)
                .fail("B01", new QueryExecutionException("B01", EngineType.POSTGRES, "timeout", null));

        CaseOutcome outcome = runner(executors(failing), alwaysPass()).run(1L, "B01", "postgres");

        assertThat(outcome.status()).isEqualTo("ERROR");
        assertThat(captured().getErrorMessage()).contains("timeout");
    }

    @Test
    void recordsErrorWhenTheComparisonEngineIsNotDeliveredYet() {
        CaseOutcome outcome = runner(executors(new FakeQueryExecutor(EngineType.POSTGRES).respond("B01", goldenRows())),
                null).run(1L, "B01", "postgres");

        assertThat(outcome.status()).isEqualTo("ERROR");
        assertThat(captured().getErrorMessage()).contains("比较引擎未实现");
    }

    @Test
    void recordsSkippedWhenTheRecordedFixtureIsMissing() {
        FakeQueryExecutor missing = new FakeQueryExecutor(EngineType.POSTGRES)
                .fail("B01", new FixtureMissingException("B01", EngineType.POSTGRES, "no recorded fixture"));

        CaseOutcome outcome = runner(executors(missing), alwaysPass()).run(1L, "B01", "postgres");

        assertThat(outcome.status()).isEqualTo("SKIPPED");
        TestResult saved = captured();
        assertThat(saved.getStatus()).isEqualTo("SKIPPED");
        assertThat(saved.getErrorMessage()).contains("no recorded fixture");
    }

    @Test
    void rerunningTheSameUnitUpdatesTheSameRow() {
        TestResult existing = new TestResult();
        existing.setId(99L);
        when(results.findByRunIdAndQueryCaseIdAndEngineProfileId(eq(1L), eq(7L), eq(5L)))
                .thenReturn(Optional.of(existing));

        runner(executors(new FakeQueryExecutor(EngineType.POSTGRES).respond("B01", goldenRows())), alwaysPass())
                .run(1L, "B01", "postgres");

        assertThat(captured().getId()).isEqualTo(99L);
    }
}
