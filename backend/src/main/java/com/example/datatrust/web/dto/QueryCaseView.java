package com.example.datatrust.web.dto;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 套件里的一条查询契约，供前端目录、覆盖矩阵与运行详情使用。
 *
 * @param engines        该用例声明的引擎实现，例如 {@code [postgres, hive, neo4j]}
 * @param implementations 实现项数量，用于 Gate 覆盖率口径
 * @param tables         契约读取的逻辑输入表（来自 suite.yaml 的 tables）
 */
@Schema(description = "套件里的一条查询契约")
public record QueryCaseView(
        @Schema(description = "用例记录 ID", example = "1")
        long id,
        @Schema(description = "业务用例编号，如 B01", example = "B01")
        String queryId,
        @Schema(description = "用例标题", example = "年度电影数")
        String title,
        @Schema(description = "层级：core / standard 等", example = "core")
        String tier,
        @Schema(description = "严重级别：CRITICAL / HIGH / MEDIUM / LOW", example = "HIGH")
        String severity,
        @Schema(description = "该用例声明的引擎实现，例如 [postgres, hive, neo4j]", example = "[\"postgres\",\"hive\",\"neo4j\"]")
        List<String> engines,
        @Schema(description = "负责人列表（来自 suite.yaml）", example = "[\"M2\",\"M3\",\"M4\"]")
        List<String> owners,
        @Schema(description = "输出列名列表", example = "[\"year\",\"entity_count\"]")
        List<String> output,
        @Schema(description = "golden 文件相对路径（相对 pack 目录）", example = "golden/B01.json")
        String golden,
        @Schema(description = "实现项数量（= engines 的个数），用于 Gate 覆盖率口径", example = "3")
        int implementations,
        @Schema(description = "查询参数键值对（来自 suite.yaml 的 params）", type = "object",
                example = "{\"year_from\":1900,\"year_to\":2030}")
        JsonNode params,
        @Schema(description = "契约读取的逻辑输入表（来自 suite.yaml 的 tables）", example = "[\"entity\"]")
        List<String> tables
) {
}
