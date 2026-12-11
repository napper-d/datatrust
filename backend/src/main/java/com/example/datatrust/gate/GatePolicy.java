package com.example.datatrust.gate;

import java.util.List;

/**
 * Gate 策略，对应 {@code docs/contracts.md} §6 的 {@code gate.yaml}。
 *
 * <p>当前使用默认值；pack 里的 {@code gate.yaml} 由后续版本加载覆盖。
 * 判定只使用前四个开关与 {@code warnOnFixtureOnly}，性能回归暂不参与（没有观测数据）。
 */
public record GatePolicy(
        boolean blockOnCaseFailure,
        boolean blockOnCriticalAssertion,
        boolean blockOnCoreQueryFailure,
        boolean warnOnAcceptedOnly,
        boolean warnOnFixtureOnly,
        double warnPerformanceRegression,
        List<String> ignoreSeverity
) {

    public static GatePolicy defaults() {
        return new GatePolicy(
                true,
                true,
                true,
                true,
                true,
                0.20,
                List.of("LOW"));
    }
}
