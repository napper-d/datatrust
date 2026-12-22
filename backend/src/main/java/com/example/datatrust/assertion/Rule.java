package com.example.datatrust.assertion;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

/**
 * 一条数据断言规则，对应 {@code packs/{packId}/rules.yaml} 的 {@code rules[]}。
 *
 * <p>四种规则共用同一组可选参数，由 {@link RulePackLoader} 按类型校验必填项。
 * {@code engine} 可选，默认 {@code postgres}；规则在对应引擎的 JDBC 连接上执行。
 */
public record Rule(String id, RuleType type, String target, Params params, String severity, String engine) {

    public Rule(String id, RuleType type, String target, Params params, String severity) {
        this(id, type, target, params, severity, "postgres");
    }

    public Rule {
        engine = (engine == null || engine.isBlank())
                ? "postgres"
                : engine.trim().toLowerCase(Locale.ROOT);
    }

    public record Params(
            List<String> columns,
            List<String> childColumns,
            String parentTable,
            List<String> parentColumns,
            BigDecimal maxRate,
            Integer min,
            Integer max,
            List<String> allowed) {
    }
}
