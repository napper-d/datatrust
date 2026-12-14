package com.example.datatrust.web.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;

/** 引擎列表项。{@code config} 只含非敏感字段，密码是占位符。 */
public record EngineView(
        Long id,
        String name,
        String type,
        String language,
        boolean enabled,
        JsonNode config,
        Instant createdAt
) {
}
