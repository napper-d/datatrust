package com.example.datatrust.web.dto;

/**
 * 导入 bench summary.csv 的结果。
 *
 * @param imported 实际写入的 observation 行数
 * @param source   写入 observation.source 的来源标签
 * @param runId    可选关联运行（未提供为 null，表示历史基线）
 */
public record ObservationImportResult(int imported, String source, Long runId) {
}
