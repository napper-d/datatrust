package com.example.datatrust.web.dto;

/**
 * 导入结果。重复导入同一版本时 {@code created=false}，其余字段反映最新结构。
 */
public record SuiteImportResult(
        Long suiteId,
        String name,
        String version,
        Long datasetId,
        int cases,
        int implementations,
        boolean created
) {
}
