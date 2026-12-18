package com.example.datatrust.suite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.config.PackLocator;
import com.example.datatrust.config.PackProperties;
import com.example.datatrust.executor.spi.EngineType;
import com.example.datatrust.executor.spi.QueryLanguage;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 计划组装：从 pack 与数据库快照拼出可执行请求，并核对 golden 契约。
 */
class CasePlannerTest {

    @TempDir
    Path root;

    private final ObjectMapper json = new ObjectMapper();
    private CasePlanner planner;
    private TestSuite suite;
    private QueryCase queryCase;

    @BeforeEach
    void setUp() throws IOException {
        Path pack = root.resolve("movie-dw");
        Files.createDirectories(pack.resolve("queries/postgres"));
        Files.createDirectories(pack.resolve("golden"));
        Files.writeString(pack.resolve("suite.yaml"), "suite:\n  id: movie-dw\n");
        Files.writeString(pack.resolve("queries/postgres/B01.sql"), "select 1 as year, 2 as entity_count");
        Files.writeString(pack.resolve("golden/B01.json"), """
                {
                  "caseId": "B01",
                  "goldenVersion": "20261202-sample",
                  "columns": ["year", "entity_count"],
                  "rowCount": 1,
                  "rows": [[1900, 1]],
                  "params": {"year_from": 1900}
                }
                """);

        suite = new TestSuite();
        suite.setId(2L);
        suite.setName("movie-dw");
        suite.setDefinition("""
                {"source":"packs/movie-dw","defaults":{"tolerance":1e-6,"timeoutMs":60000,"maxRows":10000}}
                """);

        queryCase = new QueryCase();
        queryCase.setId(7L);
        queryCase.setSuiteId(2L);
        queryCase.setQueryId("B01");
        queryCase.setDefinition("""
                {
                  "params": {"year_from": 1900},
                  "output": ["year", "entity_count"],
                  "golden": "golden/B01.json",
                  "implementations": [
                    {"engine": "postgres", "language": "SQL", "file": "queries/postgres/B01.sql"}
                  ]
                }
                """);

        EngineProfileRepository engines = mock(EngineProfileRepository.class);
        EngineProfile profile = new EngineProfile();
        profile.setId(5L);
        profile.setName("postgres");
        profile.setConfig("{\"timeoutMs\":1234,\"maxRows\":99}");
        when(engines.findByName("postgres")).thenReturn(Optional.of(profile));

        planner = new CasePlanner(new PackLocator(new PackProperties(root.toString())), engines, json);
    }

    @Test
    void keepsExplicitNullFiltersReadOnlyInRequestAndGolden() throws IOException {
        queryCase.setDefinition(queryCase.getDefinition().replace("\"year_from\": 1900", "\"genre_id\": null"));
        var file = root.resolve("movie-dw/golden/B01.json");
        Files.writeString(file, Files.readString(file).replace("\"year_from\": 1900", "\"genre_id\": null"));
        var plan = planner.plan(suite, queryCase, "postgres");
        assertThat(plan.request().parameters()).containsEntry("genre_id", null);
        assertThat(plan.golden().params()).containsEntry("genre_id", null);
        assertThatThrownBy(() -> plan.request().parameters().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> plan.golden().params().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void assemblesRequestFromPackAndCaseSnapshot() {
        CasePlan plan = planner.plan(suite, queryCase, "postgres");

        assertThat(plan.caseId()).isEqualTo("B01");
        assertThat(plan.queryCaseId()).isEqualTo(7L);
        assertThat(plan.engineType()).isEqualTo(EngineType.POSTGRES);
        assertThat(plan.request().language()).isEqualTo(QueryLanguage.SQL);
        assertThat(plan.request().body()).contains("select 1 as year");
        assertThat(plan.request().parameters()).containsEntry("year_from", 1900);
        assertThat(plan.request().timeoutMs()).isEqualTo(1234);
        assertThat(plan.request().maxRows()).isEqualTo(99);
        assertThat(plan.golden().goldenVersion()).isEqualTo("20261202-sample");
        assertThat(plan.golden().rows()).hasSize(1);
        assertThat(plan.options().tolerance()).isEqualTo(1e-6);
    }

    @Test
    void reportsMissingImplementationFileWithAnActionableMessage() throws IOException {
        Files.delete(root.resolve("movie-dw/queries/postgres/B01.sql"));

        assertThatThrownBy(() -> planner.plan(suite, queryCase, "postgres"))
                .isInstanceOf(CasePlanningException.class)
                .hasMessageContaining("queries/postgres/B01.sql")
                .hasMessageContaining("B01");
    }

    @Test
    void rejectsGoldenWhoseColumnsDisagreeWithTheContract() throws IOException {
        Files.writeString(root.resolve("movie-dw/golden/B01.json"), """
                {"caseId":"B01","goldenVersion":"v","columns":["year"],"rows":[[1900]]}
                """);

        assertThatThrownBy(() -> planner.plan(suite, queryCase, "postgres"))
                .isInstanceOf(CasePlanningException.class)
                .hasMessageContaining("golden");
    }

    @Test
    void rejectsAnEngineThatTheCaseDoesNotDeclare() {
        assertThatThrownBy(() -> planner.plan(suite, queryCase, "hive"))
                .isInstanceOf(CasePlanningException.class)
                .hasMessageContaining("没有声明 hive");
    }
}
