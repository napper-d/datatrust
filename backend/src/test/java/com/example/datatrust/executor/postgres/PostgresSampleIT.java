package com.example.datatrust.executor.postgres;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.compare.CompareOptions;
import com.example.datatrust.compare.ComparisonEngineImpl;
import com.example.datatrust.compare.ComparisonInput;
import com.example.datatrust.config.EnvPlaceholders;
import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.jdbc.JdbcConnections;
import com.example.datatrust.executor.jdbc.JdbcQueryExecutor;
import com.example.datatrust.executor.jdbc.JdbcSchemaIntrospector;
import com.example.datatrust.config.PackLocator;
import com.example.datatrust.config.PackProperties;
import com.example.datatrust.executor.spi.QueryRequest;
import com.example.datatrust.executor.spi.TableSchema;
import com.example.datatrust.suite.CasePlanner;
import com.example.datatrust.suite.GoldenCase;
import com.example.datatrust.suite.QueryCase;
import com.example.datatrust.suite.SuiteDefinition;
import com.example.datatrust.suite.SuiteYamlParser;
import com.example.datatrust.suite.TestSuite;
import com.example.datatrust.testsupport.PackFacts;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.TestInstance;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/** 手动运行 -Dtest=PostgresSampleIT。只读连接现有抽样库，不创建或装载任何表。 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PostgresSampleIT {
    private final Path pack = Path.of("../packs/movie-dw");
    private final ObjectMapper json = new ObjectMapper();
    private final TestSuite suite = new TestSuite();
    private JdbcConnections connections;
    private JdbcQueryExecutor executor;
    private CasePlanner planner;
    private List<TableSchema> tables;

    @BeforeAll
    void openSample() throws Exception {
        var config = new ObjectMapper(new YAMLFactory()).readTree(pack.resolve("engines/postgres.yaml").toFile())
                .required("engine");
        var profile = new EngineProfile();
        profile.setName("postgres");
        profile.setType("JDBC");
        profile.setLanguage("SQL");
        profile.setEnabled(true);
        profile.setConfig(json.writeValueAsString(Map.of("url", config.required("url").asText(),
                "username", config.required("username").asText(), "passwordRef", config.required("password").asText(),
                "timeoutMs", config.required("timeoutMs").asInt(), "maxRows", config.required("maxRows").asInt())));
        var profiles = mock(EngineProfileRepository.class);
        when(profiles.findByName("postgres")).thenReturn(Optional.of(profile));
        planner = new CasePlanner(new PackLocator(new PackProperties(pack.getParent().toString())), profiles, json);
        var defaults = new ExecutorProperties(60000, 10000);
        connections = new JdbcConnections(profiles, json, new EnvPlaceholders(new StandardEnvironment()), defaults);
        executor = new JdbcQueryExecutor(connections, defaults);
        var target = executor.execute(new QueryRequest("schema", "postgres", "SQL",
                "SELECT current_database(), current_schema()", Map.of(), 0, 0));
        assertThat(target.rows()).isEqualTo(List.of(List.of("movie_dw_sample", "public")));
        tables = new JdbcSchemaIntrospector(connections, "postgres").introspect();
        assertThat(tables).extracting(TableSchema::name).containsExactlyInAnyOrder("entity", "entity_genre",
                "entity_person", "entity_product", "entity_review_score", "genre_dim", "genre_entity_count",
                "movie_review_year", "person", "person_alias", "product", "product_genre", "review");
        assertThat(tables).allMatch(table -> !table.primaryKey().isEmpty());
    }

    @AfterAll
    void closePool() {
        if (connections != null) {
            connections.close();
        }
    }

    @TestFactory
    List<DynamicTest> verifyMovieRules() throws Exception {
        return PostgresRulePackTest.rules().stream().map(rule -> DynamicTest.dynamicTest(rule.id(), () -> {
            if (rule.type().equals("UNIQUENESS")) {
                var table = tables.stream().filter(t -> t.name().equals(rule.table())).findFirst().orElseThrow();
                assertThat(rule.params().columns()).isEqualTo(table.primaryKey());
            }
            var m = rule.measure(executor, "");
            String metric = rule.type().equals("NULL_RATE") ? "nulls" : "violations";
            System.out.printf("scope=sample rule=%s rows=%d %s=%d status=%s%n",
                    rule.id(), m.total(), metric, m.observed(), rule.passes(m) ? "PASS" : "FAIL");
            assertThat(m.total()).as("%s 没有样本", rule.id()).isPositive();
            assertThat(rule.passes(m)).as("%s: %s", rule.id(), m).isTrue();
        })).toList();
    }

    @TestFactory
    List<DynamicTest> verifyPostgresCases() throws Exception {
        var definition = new SuiteYamlParser().parse(pack.resolve("suite.yaml"));
        suite.setName(definition.id());
        suite.setDefinition(json.writeValueAsString(Map.of("source", "packs/movie-dw", "defaults", definition.defaults())));
        var queries = definition.cases().stream()
                .filter(q -> q.implementations().stream().anyMatch(i -> "postgres".equals(i.engine()))).toList();
        assertThat(queries).hasSize(PackFacts.movieDw().engineCount("postgres"));
        List<DynamicTest> tests = new ArrayList<>();
        for (var query : queries) {
            tests.add(DynamicTest.dynamicTest(query.queryId(), () -> verify(query, query.golden(), query.params())));
            for (var entry : query.goldenVariants().entrySet()) {
                tests.add(DynamicTest.dynamicTest(query.queryId() + "." + entry.getKey(), () -> {
                    var variant = json.readValue(pack.resolve(entry.getValue()).toFile(), GoldenCase.class);
                    verify(query, entry.getValue(), variant.params());
                }));
            }
        }
        return tests;
    }

    private void verify(SuiteDefinition.CaseDef query, String file, Map<String, Object> params) throws Exception {
        QueryCase snapshot = new QueryCase();
        snapshot.setId(1L);
        snapshot.setQueryId(query.queryId());
        snapshot.setDefinition(json.writeValueAsString(Map.of("params", params, "golden", file,
                "output", query.output(), "key", query.key(), "implementations", query.implementations())));
        var plan = planner.plan(suite, snapshot, "postgres");
        var result = executor.execute(plan.request());
        var golden = plan.golden();
        assertThat(result.truncated()).isFalse();
        assertThat(result.columns()).isEqualTo(golden.columns());
        var engine = new ComparisonEngineImpl();
        var input = new ComparisonInput(query.queryId(), result.columns(), golden.rows(), result.rows(), plan.options());
        var outcome = engine.compare(input, query.key());
        System.out.printf("%s %s rows=%d expected=%d elapsed=%dms hash=%s%n",
                file, outcome.pass() ? "PASS" : "FAIL", result.rowCount(), golden.actualRowCount(),
                result.elapsedMs(), outcome.resultHash());
        assertThat(outcome.pass()).as("%s: %s", file, outcome.diff()).isTrue();

        // 默认按多重集验收，再单独核对 SQL 的排序，以免漏掉同分时的顺序漂移。
        var ordered = new CompareOptions(plan.options().tolerance(), false, true, plan.options().nullPolicy());
        var byPosition = new ComparisonInput(query.queryId(), result.columns(), golden.rows(), result.rows(), ordered);
        var orderCheck = engine.compare(byPosition, query.key());
        assertThat(orderCheck.pass()).as("%s 排序: %s", file, orderCheck.diff()).isTrue();

        if (Boolean.getBoolean("postgres.benchmark")) {
            // 前面的首次验收和此处再执行一次作为预热。只计 execute 调用，逐轮校验放在计时区间外。
            var samples = new ArrayList<Long>();
            for (int round = 0; round <= 7; round++) {
                long start = System.nanoTime();
                var repeated = executor.execute(plan.request());
                long nanos = System.nanoTime() - start;
                assertThat(repeated.truncated()).isFalse();
                assertThat(repeated.columns()).isEqualTo(result.columns());
                assertThat(repeated.rows()).isEqualTo(result.rows());
                if (round > 0) {
                    samples.add(nanos);
                }
            }
            var output = Files.createDirectories(Path.of("target/m2-benchmark/java"));
            json.writeValue(output.resolve(Path.of(file).getFileName()).toFile(), Map.of(
                    "columns", result.columns(), "rows", result.rows(), "elapsedNs", samples,
                    "resultHash", outcome.resultHash(), "params", params, "goldenVersion", golden.goldenVersion()));
        }

        if (Boolean.getBoolean("postgres.explain")) {
            var lines = connections.read("postgres", query.queryId(), plan.request().timeoutMs(), connection ->
                    new NamedParameterJdbcTemplate(new SingleConnectionDataSource(connection, true))
                            .queryForList("EXPLAIN (ANALYZE, BUFFERS, TIMING OFF) " + plan.request().body(),
                                    plan.request().parameters(), String.class));
            System.out.println("PLAN " + file + "\n" + String.join("\n", lines));
        }
    }
}
