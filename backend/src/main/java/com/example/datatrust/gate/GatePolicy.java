package com.example.datatrust.gate;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Gate 策略，对应 {@code docs/contracts.md} §6 的 {@code gate.yaml}。
 *
 * <p>运行时由 {@link GatePolicyLoader} 从 {@code packs/<packId>/gate.yaml} 读取；
 * 文件缺失或无法定位 pack 时回落到 {@link #defaults()}（与随包的 gate.yaml 一致）。
 *
 * <p>参与判定的开关：{@code requireAllPass}、{@code blockOnCaseFailure}、
 * {@code blockOnCriticalAssertion}、{@code warnOnAcceptedOnly}、{@code warnOnFixtureOnly}、
 * {@code ignoreSeverity}。{@code blockOnCoreQueryFailure} 与 {@code warnPerformanceRegression}
 * 只解析并写入策略快照，暂不参与判定：用例没有 core/optional 分级，也没有性能观测数据。
 */
public record GatePolicy(
        boolean requireAllPass,
        boolean blockOnCaseFailure,
        boolean blockOnCriticalAssertion,
        boolean blockOnCoreQueryFailure,
        boolean warnOnAcceptedOnly,
        boolean warnOnFixtureOnly,
        double warnPerformanceRegression,
        List<String> ignoreSeverity,
        Map<String, Integer> exitCodes
) {

    /** 没有 gate.yaml 可读时，策略快照里记录的来源。 */
    public static final String SOURCE_DEFAULTS = "built-in defaults";

    public GatePolicy {
        ignoreSeverity = ignoreSeverity == null ? List.of() : List.copyOf(ignoreSeverity);
        exitCodes = exitCodes == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(exitCodes));
    }

    public static GatePolicy defaults() {
        Map<String, Integer> exitCodes = new LinkedHashMap<>();
        exitCodes.put("PASS", 0);
        exitCodes.put("WARN", 0);
        exitCodes.put("BLOCK", 1);
        return new GatePolicy(
                true,
                true,
                true,
                true,
                true,
                true,
                0.20,
                List.of("LOW"),
                exitCodes);
    }

    /** 断言严重级别是否被策略忽略：不产生判定理由，也不影响 PASS / WARN / BLOCK。 */
    public boolean ignores(String severity) {
        return severity != null && ignoreSeverity.contains(severity);
    }
}
