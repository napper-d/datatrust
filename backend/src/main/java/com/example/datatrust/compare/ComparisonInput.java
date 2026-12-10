package com.example.datatrust.compare;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 一次比较的输入。{@code expected} 通常是 golden，{@code actual} 是被测引擎结果；
 * 跨引擎比较时把其中一个引擎的结果作为 expected 即可。
 */
public record ComparisonInput(
        String caseId,
        List<String> columns,
        List<List<Object>> expected,
        List<List<Object>> actual,
        CompareOptions options
) {

    public ComparisonInput {
        Objects.requireNonNull(caseId, "caseId");
        columns = List.copyOf(columns);
        expected = copyRows(expected);
        actual = copyRows(actual);
        options = options == null ? CompareOptions.defaults() : options;
    }

    private static List<List<Object>> copyRows(List<List<Object>> rows) {
        List<List<Object>> copied = new ArrayList<>(rows.size());
        for (List<Object> row : rows) {
            copied.add(Collections.unmodifiableList(new ArrayList<>(row)));
        }
        return List.copyOf(copied);
    }
}
