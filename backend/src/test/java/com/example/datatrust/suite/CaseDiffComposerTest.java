package com.example.datatrust.suite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.config.PackLocator;
import com.example.datatrust.config.PackProperties;
import com.example.datatrust.web.dto.CaseDiff;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 跨引擎差异视图：按 key 对齐、按同一套相等规则判定状态。
 */
class CaseDiffComposerTest {

    @TempDir
    Path root;

    private final ObjectMapper json = new ObjectMapper();
    private TestRun run;
    private TestSuite suite;
    private QueryCase queryCase;
    private EngineProfile postgres;
    private EngineProfile hive;
    private TestResultRepository results;

    @BeforeEach
    void setUp() throws IOException {
        Path pack = root.resolve("movie-dw");
        Files.createDirectories(pack.resolve("golden"));
        Files.writeString(pack.resolve("suite.yaml"), "suite:\n  id: movie-dw\n");
        Files.writeString(pack.resolve("golden/B01.json"), """
                {"caseId":"B01","goldenVersion":"20261202-sample",
                 "columns":["year","entity_count"],
                 "rows":[[1900,1],[1901,2]]}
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
        queryCase.setTitle("年度电影数");
        queryCase.setDefinition("""
                {"output":["year","entity_count"],"key":["year"],"golden":"golden/B01.json",
                 "implementations":[{"engine":"postgres"},{"engine":"hive"}]}
                """);

        postgres = profile(5L, "postgres");
        hive = profile(6L, "hive");
        results = mock(TestResultRepository.class);
    }

    private static EngineProfile profile(long id, String name) {
        EngineProfile profile = new EngineProfile();
        profile.setId(id);
        profile.setName(name);
        return profile;
    }

    private CaseDiffComposer composer() {
        TestSuiteRepository suites = mock(TestSuiteRepository.class);
        when(suites.findById(2L)).thenReturn(Optional.of(suite));
        QueryCaseRepository cases = mock(QueryCaseRepository.class);
        when(cases.findBySuiteIdOrderByQueryIdAsc(2L)).thenReturn(List.of(queryCase));
        EngineProfileRepository engines = mock(EngineProfileRepository.class);
        when(engines.findAll()).thenReturn(List.of(postgres, hive));
        return new CaseDiffComposer(suites, cases, results, engines,
                new CasePlanner(new PackLocator(new PackProperties(root.toString())), engines, json), json);
    }

    /** 默认场景：hive 缺 1900，postgres 的 1901 与 golden 不同。 */
    private void stubResults() {
        stubResults(
                result(11L, 7L, 5L, "PASS", "[[1900,1],[1901,3]]"),
                result(12L, 7L, 6L, "PASS", "[[1901,2]]"));
    }

    private void stubResults(TestResult... rows) {
        when(results.findByRunIdOrderByIdAsc(1L)).thenReturn(List.of(rows));
    }

    private TestResult result(long id, long caseId, long engineId, String status, String actual) {
        TestResult row = new TestResult();
        row.setId(id);
        row.setRunId(1L);
        row.setQueryCaseId(caseId);
        row.setEngineProfileId(engineId);
        row.setStatus(status);
        row.setActual(actual);
        return row;
    }

    @Test
    void reportsMismatchAndMissingRowInOneView() {
        stubResults();

        List<CaseDiff> diffs = composer().composeAll(run);

        assertThat(diffs).hasSize(1);
        JsonNode payload = diffs.get(0).diff();
        assertThat(diffs.get(0).caseId()).isEqualTo("B01");
        assertThat(payload.path("summary").path("total").asInt()).isEqualTo(2);
        assertThat(payload.path("summary").path("mismatch").asInt()).isEqualTo(1);
        assertThat(payload.path("summary").path("missing").asInt()).isEqualTo(1);
        assertThat(payload.path("summary").path("matched").asInt()).isZero();

        JsonNode rows = payload.path("rows");
        assertThat(rows).hasSize(2);
        JsonNode first = rows.get(0);
        assertThat(first.path("key").asText()).isEqualTo("1900");
        assertThat(first.path("status").asText()).isEqualTo("MISSING");
        assertThat(first.path("postgres").path("entity_count").asInt()).isEqualTo(1);
        assertThat(first.path("hive").isNull()).isTrue();
        assertThat(rows.get(1).path("status").asText()).isEqualTo("MISMATCH");
        assertThat(rows.get(1).path("postgres").path("entity_count").asInt()).isEqualTo(3);
    }

    @Test
    void dropsCasesWhereEveryEngineMatchesTheGolden() {
        stubResults(
                result(11L, 7L, 5L, "PASS", "[[1900,1],[1901,2]]"),
                result(12L, 7L, 6L, "PASS", "[[1900,1],[1901,2]]"));

        assertThat(composer().composeAll(run)).isEmpty();
    }

    @Test
    void reportsRowsThatOnlyTheEnginesReturn() {
        stubResults(
                result(11L, 7L, 5L, "FAIL", "[[1900,1],[1901,2],[1902,7]]"),
                result(12L, 7L, 6L, "PASS", "[[1900,1],[1901,2]]"));

        JsonNode payload = composer().composeAll(run).get(0).diff();

        assertThat(payload.path("summary").path("extra").asInt()).isEqualTo(1);
        assertThat(payload.path("rows")).hasSize(1);
        assertThat(payload.path("rows").get(0).path("key").asText()).isEqualTo("1902");
        assertThat(payload.path("rows").get(0).path("status").asText()).isEqualTo("EXTRA");
        assertThat(payload.path("rows").get(0).path("golden").isMissingNode()
                || payload.path("rows").get(0).path("golden").isNull()).isTrue();
    }

    @Test
    void excludesAnEngineThatFailedToExecuteAndSaysWhy() {
        stubResults(
                result(11L, 7L, 5L, "FAIL", "[[1900,1],[1901,3]]"),
                result(12L, 7L, 6L, "ERROR", null));

        JsonNode payload = composer().composeAll(run).get(0).diff();

        assertThat(payload.path("unavailable").has("hive")).isTrue();
        assertThat(payload.path("rows")).hasSize(1);
        assertThat(payload.path("rows").get(0).path("status").asText()).isEqualTo("MISMATCH");
    }

    @Test
    void toleratesFloatingPointNoiseBelowTheSuiteTolerance() {
        stubResults(
                result(11L, 7L, 5L, "PASS", "[[1900,1.0000001],[1901,3]]"),
                result(12L, 7L, 6L, "PASS", "[[1900,1],[1901,2]]"));

        JsonNode payload = composer().composeAll(run).get(0).diff();

        assertThat(payload.path("summary").path("matched").asInt()).isEqualTo(1);
        assertThat(payload.path("summary").path("mismatch").asInt()).isEqualTo(1);
        assertThat(payload.path("rows")).hasSize(1);
        assertThat(payload.path("rows").get(0).path("key").asText()).isEqualTo("1901");
    }
}
