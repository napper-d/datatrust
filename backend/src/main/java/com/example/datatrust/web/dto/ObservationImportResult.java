package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 导入 bench summary.csv 的结果。
 *
 * @param imported 实际写入的 observation 行数
 * @param source   写入 observation.source 的来源标签
 * @param runId    可选关联运行（未提供为 null，表示历史基线）
 */
@Schema(description = "导入 bench summary.csv 的结果")
public record ObservationImportResult(
        @Schema(description = "实际写入的 observation 行数", example = "33")
        int imported,
        @Schema(description = "写入 observation.source 的来源标签", example = "bench-summary")
        String source,
        @Schema(description = "关联的运行 ID；未提供时为 null（表示历史基线）", example = "15")
        Long runId) {
}
