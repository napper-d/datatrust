package com.example.datatrust.gate;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;

/**
 * 一条判定理由。写入 {@code gate_result.reasons}，供报告与 UI 直接展示。
 *
 * @param code     稳定标识，例如 {@code CASE_FAILED}，前端按它决定图标
 * @param severity {@code BLOCKER} 或 {@code WARNING}
 */
@Schema(description = "一条 Gate 判定理由；code 为稳定标识，前端按它决定图标")
public record GateReason(
        @Schema(description = "稳定标识，例如 CASE_FAILED / CASE_ERROR / ASSERTION_FAILED / ASSERTION_MISSING / "
                + "CASE_NOT_EXECUTED / EVIDENCE_SYNTHETIC / EVIDENCE_RECORDED / ACCEPTED_ONLY", example = "CASE_FAILED")
        String code,
        @Schema(description = "BLOCKER 表示阻断（decision=BLOCK）；WARNING 表示降级为 WARN", example = "BLOCKER")
        String severity,
        @Schema(description = "面向人的说明", example = "B01 on hive 结果与 golden 不一致")
        String message,
        @Schema(description = "结构化补充信息（如 caseId / engine / resultId / ruleId），没有时为空对象", example = "{\"caseId\":\"B01\",\"engine\":\"hive\",\"resultId\":101}")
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
