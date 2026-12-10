package com.example.datatrust.compare;

/**
 * 比较选项。
 *
 * @param tolerance       浮点容差，默认 {@code 1e-6}
 * @param ignoreRowOrder  是否忽略行序（多重集比较），默认 true
 * @param mapByColumnName 是否按列名映射，默认 true
 * @param nullPolicy      NULL 等价规则
 */
public record CompareOptions(
        double tolerance,
        boolean ignoreRowOrder,
        boolean mapByColumnName,
        NullPolicy nullPolicy
) {

    public CompareOptions {
        if (tolerance < 0) {
            throw new IllegalArgumentException("tolerance must be >= 0");
        }
        if (nullPolicy == null) {
            nullPolicy = NullPolicy.NULL_EQUALS_NULL;
        }
    }

    public static CompareOptions defaults() {
        return new CompareOptions(1e-6, true, true, NullPolicy.NULL_EQUALS_NULL);
    }
}
