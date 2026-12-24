package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 导入结果。重复导入同一版本时 {@code created=false}，其余字段反映最新结构。
 */
@Schema(description = "套件导入结果；同一 dataset + name + version 重复导入时 created=false，只更新结构")
public record SuiteImportResult(
        @Schema(description = "套件 ID（重复导入同一版本时为已有套件 ID）", example = "1")
        Long suiteId,
        @Schema(description = "套件名（suite.yaml 的 suite.id）", example = "movie-dw")
        String name,
        @Schema(description = "契约版本（suite.yaml 的 suite.version）", example = "20261202")
        String version,
        @Schema(description = "数据集 ID", example = "1")
        Long datasetId,
        @Schema(description = "导入的用例数", example = "17")
        int cases,
        @Schema(description = "导入的实现项数", example = "33")
        int implementations,
        @Schema(description = "true 表示新建套件；false 表示更新已有套件结构", example = "false")
        boolean created
) {
}
