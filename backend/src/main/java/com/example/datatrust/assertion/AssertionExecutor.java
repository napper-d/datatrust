package com.example.datatrust.assertion;

import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.jdbc.JdbcConnections;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.stereotype.Component;

/**
 * 24 项数据断言的通用执行器：把 {@code rules.yaml} 的规则编译成只读聚合 SQL，
 * 在规范库（PostgreSQL 上的 {@code movie_dw_sample}）上逐条执行并给出 PASS / FAIL / ERROR / SKIPPED。
 *
 * <p>口径与 {@code docs/contracts.md} §5、§9.7 一致：
 * <ul>
 *   <li>UNIQUENESS：列组合唯一，NULL 不参与；违规数 = 非空行数 − 去重元组数。</li>
 *   <li>FOREIGN_KEY：只检查非空子键，统计在父表找不到匹配的孤儿行。</li>
 *   <li>NULL_RATE：空值率 ≤ maxRate；目标表为空时没有样本，判 FAIL。</li>
 *   <li>VALUE_RANGE：非空值必须落在 min..max 或 allowed 枚举内，NULL 不参与。</li>
 * </ul>
 */
@Component
public class AssertionExecutor {

    private final JdbcConnections connections;
    private final ExecutorProperties defaults;

    public AssertionExecutor(JdbcConnections connections, ExecutorProperties defaults) {
        this.connections = connections;
        this.defaults = defaults;
    }

    /** 单条规则的执行结果，尚未落库。 */
    public record RuleOutcome(
            Rule rule,
            String status,
            long sampleSize,
            long observed,
            String metric,
            String threshold,
            Map<String, Object> actualValue,
            Map<String, Object> evidence) {
    }

    record StatementSpec(String sql, Map<String, Object> bindings) {
    }

    /**
     * 一次取一条只读连接顺序执行全部规则。
     *
     * <p>连接不可用时整批记 SKIPPED（不重试 24 次，避免把连接超时放大 24 倍）；
     * 单条 SQL 出错只把该条记 ERROR，其余规则继续执行。
     */
    public List<RuleOutcome> execute(List<Rule> rules) {
        if (rules.isEmpty()) {
            return List.of();
        }
        var groups = new LinkedHashMap<String, List<Rule>>();
        for (Rule rule : rules) {
            groups.computeIfAbsent(rule.engine(), ignored -> new ArrayList<>()).add(rule);
        }
        Map<String, RuleOutcome> outcomes = new LinkedHashMap<>();
        for (var entry : groups.entrySet()) {
            String engine = entry.getKey();
            List<Rule> group = entry.getValue();
            try {
                List<RuleOutcome> groupOutcomes = connections.read(engine, "assertions",
                        defaults.defaultTimeoutMs(), connection -> runAll(connection, group));
                for (RuleOutcome outcome : groupOutcomes) {
                    outcomes.put(outcome.rule().id(), outcome);
                }
            } catch (RuntimeException unavailable) {
                String reason = message(unavailable);
                for (Rule rule : group) {
                    outcomes.put(rule.id(), skipped(rule, reason));
                }
            }
        }
        return rules.stream().map(rule -> outcomes.get(rule.id())).toList();
    }

    private List<RuleOutcome> runAll(Connection connection, List<Rule> rules) throws SQLException {
        var jdbc = new NamedParameterJdbcTemplate(new SingleConnectionDataSource(connection, true));
        List<RuleOutcome> outcomes = new ArrayList<>(rules.size());
        for (Rule rule : rules) {
            StatementSpec spec = null;
            // 每条规则一个保存点：单条 SQL 失败只回滚自己，不会让整个只读事务进入 aborted 状态。
            var savepoint = connection.setSavepoint();
            try {
                spec = compile(rule);
                Map<String, Object> row = jdbc.queryForMap(spec.sql(), spec.bindings());
                long total = ((Number) row.get("total")).longValue();
                long observed = ((Number) row.get("observed")).longValue();
                outcomes.add(evaluate(rule, total, observed, spec));
                connection.releaseSavepoint(savepoint);
            } catch (RuntimeException failure) {
                connection.rollback(savepoint);
                SQLException sql = sqlCause(failure);
                if (sql != null && sql.getSQLState() != null && sql.getSQLState().startsWith("08")) {
                    // 连接中途断开：后面的规则也无法执行，交给外层统一记 SKIPPED。
                    throw sql;
                }
                outcomes.add(error(rule, spec, message(failure)));
            }
        }
        return outcomes;
    }

    StatementSpec compile(Rule rule) {
        String[] target = rule.target().split("\\.");
        String table = identifier(target[0]);
        Rule.Params params = rule.params();
        return switch (rule.type()) {
            case UNIQUENESS -> {
                List<String> columns = params.columns().stream().map(AssertionExecutor::identifier).toList();
                String present = columns.stream().map(column -> column + " IS NOT NULL")
                        .collect(Collectors.joining(" AND "));
                String tuple = "(" + String.join(", ", columns) + ")";
                String expression = "count(*) FILTER (WHERE " + present + ") - count(DISTINCT " + tuple
                        + ") FILTER (WHERE " + present + ")";
                yield new StatementSpec("SELECT count(*) AS total, " + expression + " AS observed FROM " + table,
                        Map.of());
            }
            case FOREIGN_KEY -> {
                List<String> children = params.childColumns().stream().map(AssertionExecutor::identifier).toList();
                List<String> parents = params.parentColumns().stream().map(AssertionExecutor::identifier).toList();
                String parentTable = identifier(params.parentTable());
                String present = children.stream().map(column -> "t." + column + " IS NOT NULL")
                        .collect(Collectors.joining(" AND "));
                String join = IntStream.range(0, children.size())
                        .mapToObj(index -> "p." + parents.get(index) + " = t." + children.get(index))
                        .collect(Collectors.joining(" AND "));
                String expression = "count(*) FILTER (WHERE " + present
                        + " AND NOT EXISTS (SELECT 1 FROM " + parentTable + " p WHERE " + join + "))";
                yield new StatementSpec("SELECT count(*) AS total, " + expression + " AS observed FROM " + table + " t",
                        Map.of());
            }
            case NULL_RATE -> {
                String column = identifier(target[1]);
                yield new StatementSpec("SELECT count(*) AS total, count(*) - count(" + column
                        + ") AS observed FROM " + table, Map.of());
            }
            case VALUE_RANGE -> {
                String column = identifier(target[1]);
                if (params.allowed() != null && !params.allowed().isEmpty()) {
                    yield new StatementSpec("SELECT count(*) AS total, count(*) FILTER (WHERE " + column
                                    + " NOT IN (:allowed)) AS observed FROM " + table,
                            Map.of("allowed", params.allowed()));
                }
                yield new StatementSpec("SELECT count(*) AS total, count(*) FILTER (WHERE " + column
                                + " NOT BETWEEN :min AND :max) AS observed FROM " + table,
                        Map.of("min", params.min(), "max", params.max()));
            }
        };
    }

    private RuleOutcome evaluate(Rule rule, long total, long observed, StatementSpec spec) {
        Map<String, Object> actual = new LinkedHashMap<>();
        Map<String, Object> evidence = baseEvidence(rule, spec);
        evidence.put("sampleSize", total);
        evidence.put("observed", observed);
        boolean pass;
        String message;
        if (total == 0) {
            pass = false;
            message = rule.id() + "：" + rule.target() + " 没有样本，无法判定";
        } else if (rule.type() == RuleType.NULL_RATE) {
            BigDecimal rate = BigDecimal.valueOf(observed)
                    .divide(BigDecimal.valueOf(total), 6, RoundingMode.HALF_UP);
            actual.put("rate", rate);
            actual.put("nulls", observed);
            actual.put("value", percent(rate));
            pass = BigDecimal.valueOf(observed)
                    .compareTo(rule.params().maxRate().multiply(BigDecimal.valueOf(total))) <= 0;
            message = rule.id() + "：" + rule.target() + " 空值 " + observed + "/" + total
                    + "（" + percent(rate) + "），阈值 ≤ " + percent(rule.params().maxRate());
        } else {
            actual.put("violations", observed);
            actual.put("value", observed);
            pass = observed == 0;
            message = rule.id() + "：" + rule.target() + " 发现 " + observed + " 条违规（样本 " + total + " 行）";
        }
        String metric = rule.type() == RuleType.NULL_RATE ? "nulls" : "violations";
        evidence.put("metric", metric);
        evidence.put("threshold", threshold(rule));
        evidence.put("message", message);
        return new RuleOutcome(rule, pass ? "PASS" : "FAIL", total, observed, metric,
                threshold(rule), actual, evidence);
    }

    private RuleOutcome skipped(Rule rule, String reason) {
        Map<String, Object> actual = new LinkedHashMap<>();
        actual.put("value", "—");
        Map<String, Object> evidence = baseEvidence(rule, null);
        evidence.put("reason", reason);
        evidence.put("message", rule.id() + " 未执行（引擎 " + rule.engine() + " 不可达）：" + reason);
        return new RuleOutcome(rule, "SKIPPED", 0, 0, null, threshold(rule), actual, evidence);
    }

    private RuleOutcome error(Rule rule, StatementSpec spec, String reason) {
        Map<String, Object> actual = new LinkedHashMap<>();
        actual.put("value", "ERROR");
        Map<String, Object> evidence = baseEvidence(rule, spec);
        evidence.put("reason", reason);
        evidence.put("message", rule.id() + " 执行失败：" + reason);
        return new RuleOutcome(rule, "ERROR", 0, 0, null, threshold(rule), actual, evidence);
    }

    private Map<String, Object> baseEvidence(Rule rule, StatementSpec spec) {
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("scope", "sample");
        evidence.put("engine", rule.engine());
        evidence.put("ruleType", rule.type().name());
        evidence.put("threshold", threshold(rule));
        Rule.Params params = rule.params();
        Map<String, Object> raw = new LinkedHashMap<>();
        if (params.columns() != null) raw.put("columns", params.columns());
        if (params.childColumns() != null) raw.put("childColumns", params.childColumns());
        if (params.parentTable() != null) raw.put("parentTable", params.parentTable());
        if (params.parentColumns() != null) raw.put("parentColumns", params.parentColumns());
        if (params.maxRate() != null) raw.put("maxRate", params.maxRate());
        if (params.min() != null) raw.put("min", params.min());
        if (params.max() != null) raw.put("max", params.max());
        if (params.allowed() != null) raw.put("allowed", params.allowed());
        evidence.put("params", raw);
        if (spec != null) {
            evidence.put("query", spec.sql());
            if (!spec.bindings().isEmpty()) {
                evidence.put("bindings", spec.bindings());
            }
        }
        return evidence;
    }

    static String threshold(Rule rule) {
        Rule.Params params = rule.params();
        return switch (rule.type()) {
            case UNIQUENESS, FOREIGN_KEY -> "violations = 0";
            case NULL_RATE -> "≤ " + percent(params.maxRate());
            case VALUE_RANGE -> params.allowed() != null && !params.allowed().isEmpty()
                    ? "allowed: " + String.join(", ", params.allowed())
                    : "∈ [" + params.min() + ", " + params.max() + "]";
        };
    }

    private static String percent(BigDecimal ratio) {
        return ratio.multiply(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_UP).toPlainString() + "%";
    }

    private static String identifier(String value) {
        if (value == null || !value.matches("[a-z][a-z0-9_]*")) {
            throw new IllegalArgumentException("非法表名或列名：" + value);
        }
        return value;
    }

    private static SQLException sqlCause(Throwable failure) {
        Throwable cursor = failure;
        for (int depth = 0; cursor != null && depth < 20; depth++) {
            if (cursor instanceof SQLException sql) {
                return sql;
            }
            if (cursor.getCause() == cursor) {
                break;
            }
            cursor = cursor.getCause();
        }
        return null;
    }

    private static String message(Throwable failure) {
        String top = failure.getMessage() == null ? "" : failure.getMessage().strip();
        SQLException sql = sqlCause(failure);
        if (sql != null && sql.getMessage() != null && !sql.getMessage().isBlank()) {
            String detail = sql.getMessage().strip();
            if (!top.contains(detail)) {
                top = top.isBlank() ? detail : top + "：" + detail;
            }
        }
        if (top.isBlank()) {
            top = failure.getClass().getSimpleName();
        }
        return top.length() > 500 ? top.substring(0, 500) + "…" : top;
    }
}
