package com.example.datatrust.suite;

import com.example.datatrust.executor.spi.QueryResult;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 把执行结果按契约列顺序对齐。
 *
 * <p>为什么要对齐：不同引擎返回的列顺序不保证一致（Neo4j 尤其明显），而比较层只接受
 * 一份列定义。这里按列名（忽略大小写）重排，列集合不一致直接判违约。
 *
 * <p>只做重排，不做类型转换与归一化——那是比较层的事。
 */
public final class ResultAlignment {

    private ResultAlignment() {
    }

    public static List<List<Object>> align(List<String> expectedColumns, QueryResult result) {
        List<String> actualColumns = result.columns();
        Map<String, Integer> indexByName = new HashMap<>();
        Set<String> duplicates = new LinkedHashSet<>();
        for (int i = 0; i < actualColumns.size(); i++) {
            String key = normalize(actualColumns.get(i));
            if (indexByName.putIfAbsent(key, i) != null) {
                duplicates.add(actualColumns.get(i));
            }
        }

        List<String> missing = new ArrayList<>();
        int[] mapping = new int[expectedColumns.size()];
        for (int i = 0; i < expectedColumns.size(); i++) {
            Integer index = indexByName.get(normalize(expectedColumns.get(i)));
            if (index == null) {
                missing.add(expectedColumns.get(i));
            } else {
                mapping[i] = index;
            }
        }

        Set<String> expectedKeys = new LinkedHashSet<>();
        expectedColumns.forEach(column -> expectedKeys.add(normalize(column)));
        List<String> extra = actualColumns.stream()
                .filter(column -> !expectedKeys.contains(normalize(column)))
                .toList();

        if (!missing.isEmpty() || !extra.isEmpty() || !duplicates.isEmpty()) {
            throw new ColumnMismatchException(expectedColumns, actualColumns);
        }

        List<List<Object>> aligned = new ArrayList<>(result.rows().size());
        for (List<Object> row : result.rows()) {
            List<Object> projected = new ArrayList<>(mapping.length);
            for (int index : mapping) {
                projected.add(index < row.size() ? row.get(index) : null);
            }
            aligned.add(Collections.unmodifiableList(projected));
        }
        return List.copyOf(aligned);
    }

    private static String normalize(String column) {
        return column == null ? "" : column.trim().toLowerCase(Locale.ROOT);
    }
}
