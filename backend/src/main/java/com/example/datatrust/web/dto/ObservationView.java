package com.example.datatrust.web.dto;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * 性能观测的读侧 DTO：{@code metrics} 是规范化后的 JSON
 * （engine / caseId / medianMs / minMs / maxMs / rows / status）。
 */
@Schema(description = "一条性能观测记录")
public record ObservationView(
        @Schema(description = "观测记录 ID", example = "1")
        Long id,
        @Schema(description = "关联运行 ID；历史基线没有关联运行时省略", example = "15")
        Long runId,
        @Schema(description = "来源标签（如 bench summary.csv 的来源或 manual）", example = "bench-summary")
        String source,
        @Schema(description = "规范化后的指标 JSON：engine / caseId / medianMs / minMs / maxMs / rows / status",
                type = "object",
                example = "{\"engine\":\"postgres\",\"caseId\":\"B01\",\"medianMs\":120,\"minMs\":110,"
                        + "\"maxMs\":135,\"rows\":120,\"status\":\"PASS\"}")
        JsonNode metrics,
        @Schema(description = "导入时间（UTC，ISO-8601）", example = "2026-12-23T08:00:00Z")
        Instant createdAt) {
}
