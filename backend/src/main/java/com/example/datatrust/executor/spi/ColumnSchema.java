package com.example.datatrust.executor.spi;

/**
 * 列结构快照。
 */
public record ColumnSchema(
        String name,
        String type,
        boolean nullable
) {
}
