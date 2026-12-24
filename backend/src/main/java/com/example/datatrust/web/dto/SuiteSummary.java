package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** 套件列表项。 */
@Schema(description = "已导入套件的摘要")
public record SuiteSummary(
        @Schema(description = "套件 ID", example = "1")
        Long id,
        @Schema(description = "套件名", example = "movie-dw")
        String name,
        @Schema(description = "契约版本", example = "20261202")
        String version,
        @Schema(description = "数据集名", example = "movie_dw")
        String dataset,
        @Schema(description = "用例数", example = "17")
        int cases,
        @Schema(description = "实现项数", example = "33")
        int implementations,
        @Schema(description = "导入时间（UTC，ISO-8601）", example = "2026-12-23T08:00:00Z")
        Instant createdAt
) {
}
