package com.example.datatrust.compare;

/**
 * NULL 的等价规则。
 */
public enum NullPolicy {
    /** NULL 只与 NULL 相等（默认）。 */
    NULL_EQUALS_NULL,
    /** 把 NULL 当作一个普通值参与比较。 */
    NULL_AS_VALUE
}
