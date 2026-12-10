package com.example.datatrust.executor.spi;

import java.util.List;

/**
 * 表结构快照。用于 UI 展示、规则校验与差异定位。
 */
public record TableSchema(
        String name,
        List<ColumnSchema> columns,
        List<String> primaryKey
) {

    public TableSchema {
        columns = List.copyOf(columns);
        primaryKey = List.copyOf(primaryKey);
    }
}
