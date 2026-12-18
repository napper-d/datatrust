package com.example.datatrust.suite;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 一份 golden 标准答案。字段与 {@code packs/{packId}/golden/*.json} 对应。
 *
 * @param caseId        用例编号
 * @param goldenVersion 标准答案版本，写进 {@code test_result.golden_version}
 * @param columns       输出列顺序，比较与对齐都以此为准
 * @param rows          行数据，元素允许 {@code null}
 * @param rowCount      文件声明的行数，仅用于诊断；实际行数以 {@code rows.size()} 为准
 * @param params        生成 golden 时使用的参数，用于核对与 {@code suite.yaml} 一致
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GoldenCase(
        String caseId,
        String goldenVersion,
        List<String> columns,
        List<List<Object>> rows,
        Integer rowCount,
        Map<String, Object> params
) {

    public GoldenCase {
        columns = columns == null ? List.of() : List.copyOf(columns);
        rows = rows == null ? List.of() : List.copyOf(rows);
        // 与 QueryRequest 保持一致：未指定的筛选条件（如 genre_id、B06 的 person_id）允许显式为 null。
        params = params == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(params));
    }

    public int actualRowCount() {
        return rows.size();
    }
}
