package com.example.datatrust.executor.postgres;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.config.EnvPlaceholders;
import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.jdbc.JdbcConnections;
import com.example.datatrust.executor.jdbc.JdbcQueryExecutor;
import com.example.datatrust.executor.jdbc.JdbcSchemaIntrospector;
import com.example.datatrust.executor.spi.ColumnSchema;
import com.example.datatrust.executor.spi.QueryExecutionException;
import com.example.datatrust.executor.spi.QueryRequest;
import com.example.datatrust.executor.spi.QueryResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.DriverManager;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
class PostgresExecutorTest {
    @Container
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16");

    private static final ExecutorProperties DEFAULTS = new ExecutorProperties(5000, 3);
    private static JdbcConnections connections;
    private static JdbcQueryExecutor executor;

    @BeforeAll
    static void setup() throws Exception {
        try (var c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             var s = c.createStatement()) {
            s.execute("CREATE TABLE example (a int, b text, rating numeric(6,3), PRIMARY KEY (b,a))");
            s.execute("INSERT INTO example VALUES (1,'movie',4.125)");
            s.execute("CREATE TABLE no_key (x int)");
        }
        connections = connect(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword(), DEFAULTS);
        executor = new JdbcQueryExecutor(connections, DEFAULTS);
    }

    static JdbcConnections connect(String url, String user, String password, ExecutorProperties defaults)
            throws Exception {
        var repo = mock(EngineProfileRepository.class);
        var json = new ObjectMapper();
        var profile = new EngineProfile();
        profile.setConfig(json.writeValueAsString(Map.of("url", url, "username", user,
                "passwordRef", "${POSTGRES_PASSWORD}")));
        when(repo.findByName("postgres")).thenReturn(Optional.of(profile));
        return new JdbcConnections(repo, json,
                new EnvPlaceholders(new MockEnvironment().withProperty("POSTGRES_PASSWORD", password)), defaults);
    }

    @AfterAll
    static void closePool() {
        if (connections != null) {
            connections.close();
        }
    }

    private QueryResult execute(String sql, Map<String, Object> params, int timeout, int max) {
        return executor.execute(new QueryRequest("test", "postgres", "SQL",
                sql, params, timeout, max));
    }

    private QueryResult query(String sql) {
        return execute(sql, Map.of(), 0, 0);
    }

    @Test
    void bindsRepeatedNamedParametersAndKeepsAliasesAndNumericPrecision() {
        var result = execute("-- header\nWITH x AS (SELECT * FROM example WHERE a=:id) " +
                "SELECT rating AS score, :id::int AS number, NULL::text AS note FROM x;",
                Map.of("id", 1), 0, 0);
        assertThat(result.columns()).containsExactly("score", "number", "note");
        assertThat(result.rows().getFirst()).containsExactly(new BigDecimal("4.125"), 1, null);
        assertThat(result.evidenceSource()).isEqualTo("LIVE");
    }

    @Test
    void bindsQuotesAndSemicolonsAsData() {
        String title = "O'Brien; :other";
        var result = execute("SELECT :title::text AS title", Map.of("title", title), 0, 0);
        assertThat(result.rows()).isEqualTo(List.of(List.of(title)));
    }

    @Test
    void bindsNullFiltersAndKeepsEmptyResultMetadata() {
        var params = Collections.<String, Object>singletonMap("id", null);
        assertThat(execute("SELECT :id::int IS NULL", params, 0, 0).rows()).isEqualTo(List.of(List.of(true)));
        var empty = query("SELECT a, b FROM example WHERE false");
        assertThat(empty.columns()).containsExactly("a", "b");
        assertThat(empty.rows()).isEmpty();
        assertThat(empty.truncated()).isFalse();
    }

    @Test
    void enforcesDefaultLimitWithoutFalseTruncation() {
        assertThat(query("SELECT generate_series(1,3)").truncated()).isFalse();
        var result = query("SELECT generate_series(1,4)");
        assertThat(result.rowCount()).isEqualTo(3);
        assertThat(result.truncated()).isTrue();
    }

    @Test
    void preservesOrderingAndExplicitLimit() {
        var result = execute("SELECT generate_series(1000,1,-1)", Map.of(), 0, 600);
        assertThat(result.rowCount()).isEqualTo(600);
        assertThat(result.rows().getLast()).containsExactly(401);
        assertThat(result.truncated()).isTrue();
    }

    @Test
    void rejectsWritesAndMultipleStatements() {
        for (String sql : List.of("DELETE FROM example", "CREATE TABLE test(i int)", "SELECT 1; SELECT 2")) {
            assertThatThrownBy(() -> query(sql)).isInstanceOf(QueryExecutionException.class);
        }
    }

    @Test
    void databaseEnforcesReadOnlyEvenForDataModifyingCte() {
        assertThat(query("SELECT current_setting('transaction_read_only')").rows()).isEqualTo(List.of(List.of("on")));
        assertThatThrownBy(() -> query("WITH d AS (DELETE FROM example RETURNING a) SELECT * FROM d"))
                .isInstanceOf(QueryExecutionException.class).hasMessageContaining("只读");
        assertThat(query("SELECT a FROM example").rowCount()).isEqualTo(1);
    }

    @Test
    void cancelsSlowStatementAndResetsTimeout() {
        assertThatThrownBy(() -> execute("SELECT pg_sleep(2)", Map.of(), 50, 1))
                .isInstanceOf(QueryExecutionException.class).hasMessageContaining("超时");
        assertThat(query("SELECT current_setting('statement_timeout')").rows()).isEqualTo(List.of(List.of("5s")));
    }

    @Test
    void fillsMissingParametersWithNullAndTranslatesSqlErrors() {
        var result = query("SELECT :unknown::int AS missing");
        assertThat(result.rows()).hasSize(1);
        assertThat(result.rows().getFirst().get(0)).isNull();
        assertThatThrownBy(() -> query("SELECT * FROM missing_relation"))
                .isInstanceOf(QueryExecutionException.class).hasMessageContaining("42P01");
    }

    @Test
    void detectsBadRowsWithoutWritingToTheSampleDatabase() throws Exception {
        // 仅当前语句可见的测试行。两种合法来源不能误判成重复，NULL 评分单独判空。
        String fixture = """
                WITH entity_genre(entity_id, genre_id, source) AS (
                    VALUES (1, 1, 'imdb'), (1, 1, 'amazon'), (1, 1, 'imdb'), (1, 1, NULL), (1, 1, NULL)
                ), product(asin, v8_class) AS (VALUES (1, 'movie'), (2, 'unknown')),
                review(asin, rating) AS (VALUES (1, 1), (2, 5), (3, 6), (NULL, NULL)),
                entity_person(role) AS (VALUES ('actor'), ('director'), ('invalid'))
                """;
        var expected = List.of("PK_entity_genre", "FK_review_asin", "null_review_rating",
                "rating_range", "v8_class_enum", "role_enum");
        var rules = PostgresRulePackTest.rules().stream().filter(r -> expected.contains(r.id())).toList();
        assertThat(rules).hasSize(expected.size());
        for (var rule : rules) {
            var measurement = rule.measure(executor, fixture);
            assertThat(measurement.observed()).as(rule.id()).isEqualTo(1);
            assertThat(rule.passes(measurement)).as(rule.id()).isFalse();
        }
    }

    @Test
    void readsColumnsAndCompositeKeyInDeclaredOrder() {
        var tables = new JdbcSchemaIntrospector(connections, "postgres").introspect();
        assertThat(tables).hasSize(2);
        assertThat(tables.getFirst().name()).isEqualTo("example");
        assertThat(tables.getFirst().primaryKey()).containsExactly("b", "a");
        assertThat(tables.getFirst().columns()).containsExactly(new ColumnSchema("a", "integer", false),
                new ColumnSchema("b", "text", false), new ColumnSchema("rating", "numeric(6,3)", true));
        assertThat(tables.getLast().primaryKey()).isEmpty();
    }
}
