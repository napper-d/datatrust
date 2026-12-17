package com.example.datatrust.executor.postgres;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.datatrust.executor.spi.EngineType;
import com.example.datatrust.executor.spi.QueryLanguage;
import com.example.datatrust.executor.spi.QueryRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** 电影包的独立验收。只在测试中执行，不写 assertion_result，也不参与 Gate。 */
class PostgresRulePackTest {
    private static final Path FILE = Path.of("../packs/movie-dw/rules.yaml");

    record Params(List<String> columns, List<String> childColumns, String parentTable,
                  List<String> parentColumns, BigDecimal maxRate, Integer min, Integer max, List<String> allowed) {}

    record Rule(String id, String type, String target, Params params, String severity) {
        String table() {
            return identifier(target.split("\\.")[0]);
        }

        private static String identifier(String value) {
            if (!value.matches("[a-z][a-z0-9_]*")) {
                throw new IllegalArgumentException("非法表名或列名：" + value);
            }
            return value;
        }

        /** 每种检查都返回总行数及关注的行数。NULL_RATE 的分子是空值数，不能直接当作违规数。 */
        Measurement measure(PostgresQueryExecutor executor, String fixture) {
            String table = table();
            String column = target.contains(".") ? identifier(target.substring(target.indexOf('.') + 1)) : null;
            String expression;
            Map<String, Object> bindings = Map.of();
            switch (type) {
                case "UNIQUENESS" -> {
                    var keys = params.columns().stream().map(Rule::identifier).toList();
                    String present = String.join(" IS NOT NULL AND ", keys) + " IS NOT NULL";
                    String tuple = "(" + String.join(", ", keys) + ")";
                    expression = "count(*) FILTER (WHERE " + present + ") - count(DISTINCT " + tuple
                            + ") FILTER (WHERE " + present + ")";
                }
                case "FOREIGN_KEY" -> {
                    // 当前模板的七条关系都是单列外键。
                    assertThat(params.childColumns()).hasSize(1);
                    assertThat(params.parentColumns()).hasSize(1);
                    String child = "t." + identifier(params.childColumns().getFirst());
                    String parent = "p." + identifier(params.parentColumns().getFirst());
                    expression = "count(*) FILTER (WHERE " + child + " IS NOT NULL AND NOT EXISTS (SELECT 1 FROM "
                            + identifier(params.parentTable()) + " p WHERE " + parent + " = " + child + "))";
                }
                case "NULL_RATE" -> expression = "count(*) - count(" + column + ")";
                case "VALUE_RANGE" -> {
                    if (params.allowed() != null) {
                        expression = "count(*) FILTER (WHERE " + column + " NOT IN (:allowed))";
                        bindings = Map.of("allowed", params.allowed());
                    } else {
                        expression = "count(*) FILTER (WHERE " + column + " NOT BETWEEN :min AND :max)";
                        bindings = Map.of("min", params.min(), "max", params.max());
                    }
                }
                default -> throw new IllegalArgumentException("未知规则：" + type);
            }
            String sql = fixture + "SELECT count(*), " + expression + " FROM " + table + " t";
            var result = executor.execute(new QueryRequest(id, EngineType.POSTGRES, QueryLanguage.SQL,
                    sql, bindings, 0, 1));
            var row = result.rows().getFirst();
            return new Measurement(((Number) row.get(0)).longValue(), ((Number) row.get(1)).longValue());
        }

        boolean passes(Measurement m) {
            if (m.total() == 0) {
                return false;
            }
            if (!type.equals("NULL_RATE")) {
                return m.observed() == 0;
            }
            return BigDecimal.valueOf(m.observed()).compareTo(params.maxRate().multiply(BigDecimal.valueOf(m.total()))) <= 0;
        }
    }

    record Measurement(long total, long observed) {}

    static List<Rule> rules() throws IOException {
        var mapper = new ObjectMapper(new YAMLFactory());
        var root = mapper.readTree(FILE.toFile());
        assertThat(root.at("/pack/id").asText()).isEqualTo("movie-dw");
        return List.of(mapper.treeToValue(root.required("rules"), Rule[].class));
    }

    @Test
    void keepsTheFourContractGroupsAndDistinctIds() throws IOException {
        var rules = rules();
        assertThat(rules).extracting(Rule::id).doesNotHaveDuplicates().doesNotContainNull();
        var counts = rules.stream().collect(Collectors.groupingBy(Rule::type, Collectors.counting()));
        assertThat(counts).isEqualTo(Map.of("UNIQUENESS", 10L, "FOREIGN_KEY", 7L, "NULL_RATE", 4L, "VALUE_RANGE", 3L));
        assertThat(rules).allSatisfy(rule -> assertThat(rule.severity()).isIn("CRITICAL", "HIGH", "MEDIUM", "LOW"));
    }

    @Test
    void preservesThresholdsAndEnumerations() throws IOException {
        var byId = rules().stream().collect(Collectors.toMap(Rule::id, Function.identity()));
        var year = byId.get("null_entity_year");
        assertThat(year.passes(new Measurement(100, 65))).isTrue();
        assertThat(year.passes(new Measurement(10000, 6501))).isFalse();
        assertThat(year.passes(new Measurement(0, 0))).isFalse();
        for (String id : List.of("null_review_rating", "null_review_date", "null_product_v8_class")) {
            assertThat(byId.get(id).params().maxRate()).isZero();
        }
        assertThat(byId.get("rating_range").params().min()).isEqualTo(1);
        assertThat(byId.get("rating_range").params().max()).isEqualTo(5);
        assertThat(byId.get("role_enum").params().allowed()).containsExactlyInAnyOrder("actor", "director");
        assertThat(byId.get("v8_class_enum").params().allowed()).containsExactlyInAnyOrder(
                "movie", "not_applicable", "non_movie", "series", "concert_or_other", "collection", "uncertain");
    }
}
