package com.example.datatrust.gate;

/**
 * Gate 结论。与 {@code gate_result.decision} 取值一致。
 *
 * <p>100% 验收口径：只有“全部用例通过且没有未豁免失败”才是 {@code PASS}。
 */
public enum GateDecision {
    PASS("通过"),
    WARN("有条件通过"),
    BLOCK("阻断");

    private final String label;

    GateDecision(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
