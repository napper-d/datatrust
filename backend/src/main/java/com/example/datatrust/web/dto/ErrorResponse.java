package com.example.datatrust.web.dto;

import java.util.Map;

/** 统一错误模型，见 {@code docs/contracts.md} §7。 */
public record ErrorResponse(
        String code,
        String message,
        Map<String, Object> details,
        String traceId
) {
}
