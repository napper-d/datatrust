package com.example.datatrust.assertion;

import java.math.BigDecimal;
import java.util.List;

/**
 * 一条数据断言规则，对应 {@code packs/{packId}/rules.yaml} 的 {@code rules[]}。
 *
 * <p>四种规则共用同一组可选参数，由 {@link RulePackLoader} 按类型校验必填项。
 */
public record Rule(String id, RuleType type, String target, Params params, String severity) {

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
