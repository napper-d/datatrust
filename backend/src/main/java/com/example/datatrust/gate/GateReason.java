package com.example.datatrust.gate;

import java.util.Map;

/**
 * 一条判定理由。写入 {@code gate_result.reasons}，供报告与 UI 直接展示。
 *
 * @param code     稳定标识，例如 {@code CASE_FAILED}，前端按它决定图标
 * @param severity {@code BLOCKER} 或 {@code WARNING}
 */
public record GateReason(
        String code,
        String severity,
        String message,
        Map<String, Object> details
) {

    public static final String BLOCKER = "BLOCKER";
    public static final String WARNING = "WARNING";

    public static GateReason blocker(String code, String message, Map<String, Object> details) {
        return new GateReason(code, BLOCKER, message, details);
    }

    public static GateReason warning(String code, String message, Map<String, Object> details) {
        return new GateReason(code, WARNING, message, details);
    }
}
