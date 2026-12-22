package com.example.datatrust.assertion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.config.EnvPlaceholders;
import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.jdbc.JdbcConnections;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.DriverManager;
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

/** 四种规则类型在真实 PostgreSQL 上的语义与边界。 */
@Testcontainers(disabledWithoutDocker = true)
class AssertionExecutorTest {

    @Container
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final ExecutorProperties DEFAULTS = new ExecutorProperties(10_000, 100);
    private static JdbcConnections connections;
    private static AssertionExecutor executor;

    @BeforeAll
    static void setup() throws Exception {
        try (var c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             var s = c.createStatement()) {
            s.execute("CREATE TABLE product (asin text, v8_class text)");
            s.execute("CREATE TABLE review (review_id text, asin text, rating numeric, review_date date)");
            s.execute("CREATE TABLE genre_dim (genre_id int)");
            s.execute("CREATE TABLE product_genre (asin text, genre_id int, source text)");
            s.execute("CREATE TABLE empty_t (x int)");

            s.execute("INSERT INTO product VALUES ('p1','movie'), ('p1','movie'), ('p2','unknown_class'), ('p3',NULL)");
            s.execute("INSERT INTO genre_dim VALUES (1), (2)");
            s.execute("INSERT INTO product_genre VALUES ('p1',1,'a'), ('p1',1,'a'), ('p1',2,'a'), ('p1',2,'b'), "
                    + "(NULL,1,'a'), ('p1',9,'a')");
            s.execute("INSERT INTO review VALUES ('r1','p1',5,'2020-01-01'), ('r2','missing',0,NULL), "
                    + "('r3',NULL,NULL,'2020-01-02'), (NULL,'p1',4,'2020-01-03')");
        }
        connections = connect(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
        executor = new AssertionExecutor(connections, DEFAULTS);
    }

    static JdbcConnections connect(String url, String user, String password) throws Exception {
        var repo = mock(EngineProfileRepository.class);
        var json = new ObjectMapper();
        var profile = new EngineProfile();
        profile.setConfig(json.writeValueAsString(Map.of("url", url, "username", user,
                "passwordRef", "${POSTGRES_PASSWORD}")));
        when(repo.findByName("postgres")).thenReturn(Optional.of(profile));
        return new JdbcConnections(repo, json,
                new EnvPlaceholders(new MockEnvironment().withProperty("POSTGRES_PASSWORD", password)), DEFAULTS);
    }

    @AfterAll
    static void closePool() {
        if (connections != null) {
            connections.close();
        }
    }

    private static Rule.Params uniqueness(String... columns) {
        return new Rule.Params(List.of(columns), null, null, null, null, null, null, null);
    }

    private static Rule.Params foreignKey(List<String> child, String parentTable, List<String> parent) {
        return new Rule.Params(null, child, parentTable, parent, null, null, null, null);
    }

    private static Rule.Params nullRate(String maxRate) {
        return new Rule.Params(null, null, null, null, new BigDecimal(maxRate), null, null, null);
    }

    private static Rule.Params range(Integer min, Integer max) {
        return new Rule.Params(null, null, null, null, null, min, max, null);
    }

    private static Rule.Params allowed(String... values) {
        return new Rule.Params(null, null, null, null, null, null, null, List.of(values));
    }

    private static Rule rule(String id, RuleType type, String target, Rule.Params params) {
        return new Rule(id, type, target, params, type == RuleType.UNIQUENESS ? "CRITICAL" : "HIGH");
    }

    @Test
    void uniquenessIgnoresNullsAndCountsDuplicateCompositeTuples() {
        var outcomes = executor.execute(List.of(
                rule("u_asin", RuleType.UNIQUENESS, "product", uniqueness("asin")),
                rule("u_composite", RuleType.UNIQUENESS, "product_genre", uniqueness("asin", "genre_id", "source")),
                rule("u_ok", RuleType.UNIQUENESS, "review", uniqueness("review_id"))));
        assertThat(outcomes.get(0).status()).isEqualTo("FAIL");
        assertThat(outcomes.get(0).sampleSize()).isEqualTo(4);
        assertThat(outcomes.get(0).observed()).isEqualTo(1);
        assertThat(outcomes.get(0).actualValue()).containsEntry("violations", 1L);
        assertThat(outcomes.get(0).evidence()).containsEntry("scope", "sample")
                .containsEntry("metric", "violations").containsKey("query");

        assertThat(outcomes.get(1).status()).isEqualTo("FAIL");
        assertThat(outcomes.get(1).sampleSize()).isEqualTo(6);
        assertThat(outcomes.get(1).observed()).isEqualTo(1);

        // review_id 四行里有一个 NULL 不参与唯一性，其余三个互不相同
        assertThat(outcomes.get(2).status()).isEqualTo("PASS");
        assertThat(outcomes.get(2).observed()).isZero();
    }

    @Test
    void foreignKeyOnlyChecksNonNullChildKeys() {
        var outcomes = executor.execute(List.of(
                rule("fk_review", RuleType.FOREIGN_KEY, "review",
                        foreignKey(List.of("asin"), "product", List.of("asin"))),
                rule("fk_genre", RuleType.FOREIGN_KEY, "product_genre",
                        foreignKey(List.of("genre_id"), "genre_dim", List.of("genre_id")))));
        assertThat(outcomes.get(0).status()).isEqualTo("FAIL");
        assertThat(outcomes.get(0).sampleSize()).isEqualTo(4);
        assertThat(outcomes.get(0).observed()).isEqualTo(1); // r2 -> missing；r3 的 NULL 不计
        assertThat(outcomes.get(0).evidence()).containsEntry("threshold", "violations = 0");

        assertThat(outcomes.get(1).status()).isEqualTo("FAIL");
        assertThat(outcomes.get(1).observed()).isEqualTo(1); // ('p1', 9, 'a')
    }

    @Test
    void nullRateComparesAgainstMaxRateAndFailsOnEmptyTable() {
        var outcomes = executor.execute(List.of(
                rule("nr_pass", RuleType.NULL_RATE, "review.rating", nullRate("0.25")),
                rule("nr_fail", RuleType.NULL_RATE, "review.rating", nullRate("0.20")),
                rule("nr_empty", RuleType.NULL_RATE, "empty_t.x", nullRate("1.0"))));
        assertThat(outcomes.get(0).status()).isEqualTo("PASS");
        assertThat(outcomes.get(0).sampleSize()).isEqualTo(4);
        assertThat(outcomes.get(0).observed()).isEqualTo(1);
        assertThat(outcomes.get(0).actualValue()).containsEntry("nulls", 1L)
                .containsEntry("rate", new BigDecimal("0.250000")).containsEntry("value", "25.00%");
        assertThat(outcomes.get(0).evidence()).containsEntry("threshold", "≤ 25.00%");

        assertThat(outcomes.get(1).status()).isEqualTo("FAIL");
        assertThat(outcomes.get(1).observed()).isEqualTo(1);

        assertThat(outcomes.get(2).status()).isEqualTo("FAIL");
        assertThat(outcomes.get(2).sampleSize()).isZero();
        assertThat(outcomes.get(2).evidence().get("message").toString()).contains("没有样本");
    }

    @Test
    void valueRangeHandlesBoundsEnumerationsAndNulls() {
        var outcomes = executor.execute(List.of(
                rule("range_fail", RuleType.VALUE_RANGE, "review.rating", range(1, 5)),
                rule("range_ok", RuleType.VALUE_RANGE, "review.rating", range(0, 5)),
                rule("enum_fail", RuleType.VALUE_RANGE, "product.v8_class", allowed("movie", "series"))));
        assertThat(outcomes.get(0).status()).isEqualTo("FAIL");
        assertThat(outcomes.get(0).observed()).isEqualTo(1); // rating = 0；NULL 不计
        assertThat(outcomes.get(0).evidence()).containsEntry("threshold", "∈ [1, 5]");
        assertThat(outcomes.get(0).evidence()).containsEntry("bindings", Map.of("min", 1, "max", 5));

        assertThat(outcomes.get(1).status()).isEqualTo("PASS");

        assertThat(outcomes.get(2).status()).isEqualTo("FAIL");
        assertThat(outcomes.get(2).observed()).isEqualTo(1); // unknown_class；NULL 不计
        assertThat(outcomes.get(2).evidence()).containsEntry("threshold", "allowed: movie, series");
        assertThat(outcomes.get(2).evidence()).containsEntry("bindings",
                Map.of("allowed", List.of("movie", "series")));
    }

    @Test
    void brokenSqlMarksOnlyThatRuleErrorAndMissingEngineSkipsEverything() {
        var outcomes = executor.execute(List.of(
                rule("missing_table", RuleType.UNIQUENESS, "no_such_table", uniqueness("id")),
                rule("still_runs", RuleType.UNIQUENESS, "review", uniqueness("review_id"))));
        assertThat(outcomes.get(0).status()).isEqualTo("ERROR");
        assertThat(outcomes.get(0).evidence()).containsKey("reason").containsKey("query");
        assertThat(outcomes.get(0).actualValue()).containsEntry("value", "ERROR");
        assertThat(outcomes.get(1).status()).isEqualTo("PASS");

        // 没有注册 postgres 引擎配置：连接不可用，整批 SKIPPED 而不是逐条重试超时
        var repo = mock(EngineProfileRepository.class);
        when(repo.findByName("postgres")).thenReturn(Optional.empty());
        var offline = new JdbcConnections(repo, new ObjectMapper(),
                new EnvPlaceholders(new MockEnvironment().withProperty("POSTGRES_PASSWORD", "x")), DEFAULTS);
        try {
            var skipped = new AssertionExecutor(offline, DEFAULTS).execute(List.of(
                    rule("a", RuleType.NULL_RATE, "review.rating", nullRate("0.0")),
                    rule("b", RuleType.NULL_RATE, "review.rating", nullRate("0.0"))));
            assertThat(skipped).allSatisfy(outcome -> {
                assertThat(outcome.status()).isEqualTo("SKIPPED");
                assertThat(outcome.evidence()).containsEntry("scope", "sample").containsKey("reason");
            });
        } finally {
            offline.close();
        }
    }
}
