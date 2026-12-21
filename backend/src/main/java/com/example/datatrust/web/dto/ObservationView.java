package com.example.datatrust.web.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;

/**
 * 性能观测的读侧 DTO：{@code metrics} 是规范化后的 JSON
 * （engine / caseId / medianMs / minMs / maxMs / rows / status）。
 */
public record ObservationView(
        Long id,
        Long runId,
        String source,
        JsonNode metrics,
        Instant createdAt) {
}
