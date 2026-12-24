package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;

/** 统一错误模型，见 {@code docs/contracts.md} §7。 */
@Schema(description = "统一错误响应。所有非 2xx 响应都使用这个形状，code 取自 ErrorCode")
public record ErrorResponse(
        @Schema(description = "错误码：INVALID_REQUEST / INVALID_SUITE / NOT_FOUND / PACK_NOT_FOUND / STATE_CONFLICT / "
                + "CONTRACT_VIOLATION / INTERNAL", example = "INVALID_REQUEST")
        String code,
        @Schema(description = "面向人的错误说明（中文），可能随上下文变化，不要用它做程序分支", example = "缺少 runId 字段")
        String message,
        @Schema(description = "结构化补充信息，按错误码不同而不同；没有补充时为空对象", example = "{}")
        Map<String, Object> details,
        @Schema(description = "请求追踪 ID，同时写入服务端日志，便于排查", example = "6f1c2a9b")
        String traceId
) {
}
