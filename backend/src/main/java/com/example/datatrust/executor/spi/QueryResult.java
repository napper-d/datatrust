package com.example.datatrust.executor.spi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 一次查询执行的结果。
 *
 * <p>行内元素允许为 {@code null}（数据库 NULL）；列名不允许为 null。
 * 结果在构造时做防御性拷贝，调用方可以安全地跨线程读取。
 *
 * @param columns   列名，保持查询返回顺序
 * @param rows      行数据，保持查询返回顺序
 * @param elapsedMs 执行耗时（不含归一化与比较）
 * @param truncated 是否因为 {@code maxRows} 被截断
 */
public record QueryResult(
        List<String> columns,
        List<List<Object>> rows,
        long elapsedMs,
        boolean truncated
) {

    public QueryResult {
        columns = List.copyOf(columns);
        List<List<Object>> copiedRows = new ArrayList<>(rows.size());
        for (List<Object> row : rows) {
            copiedRows.add(Collections.unmodifiableList(new ArrayList<>(row)));
        }
        rows = List.copyOf(copiedRows);
    }

    public int rowCount() {
        return rows.size();
    }
}
