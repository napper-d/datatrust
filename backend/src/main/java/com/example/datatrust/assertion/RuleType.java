package com.example.datatrust.assertion;

/** {@code rules.yaml} 支持的四种断言类型，语义见 {@code docs/contracts.md} §5。 */
public enum RuleType {
    UNIQUENESS,
    FOREIGN_KEY,
    NULL_RATE,
    VALUE_RANGE
}
