package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 触发一次 Gate 评估。{@code runId} 必填。
 */
@Schema(description = "触发 Gate 评估的请求体")
public record EvaluateGateRequest(
        @Schema(description = "要评估的运行 ID；必填，缺失返回 400 INVALID_REQUEST", example = "15")
        Long runId
) {
}
