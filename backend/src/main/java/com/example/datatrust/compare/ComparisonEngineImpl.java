package com.example.datatrust.compare;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import org.springframework.stereotype.Component;

/** 无状态比较器。所有匹配状态都属于单次调用，可供不同引擎并行使用。 */
@Component
public final class ComparisonEngineImpl implements KeyedComparisonEngine {
    private record Row(List<Object> values, List<String> key, String hash) {}

    @Override
    public ComparisonOutcome compare(ComparisonInput input, List<String> keyColumns) {
        long start = System.nanoTime();
        var options = input.options();
        if (!Double.isFinite(options.tolerance())) {
            throw new IllegalArgumentException("容差必须是有限数值");
        }
        var columns = input.columns();
        int[] keys = keyColumns.stream().mapToInt(name -> {
            for (int i = 0; i < columns.size(); i++) {
                if (columns.get(i).equalsIgnoreCase(name)) {
                    return i;
                }
            }
            throw new IllegalArgumentException("行标识列不存在：" + name);
        }).toArray();

        var expected = rows(input.expected(), columns, keys, options.ignoreRowOrder());
        var actual = rows(input.actual(), columns, keys, options.ignoreRowOrder());
        var matching = new Matching(expected, actual, options.tolerance());
        if (options.ignoreRowOrder()) {
            matching.matchUnordered();
        } else {
            matching.matchPositions();
        }
        Diff diff = matching.diff(columns, keys.length > 0, options.ignoreRowOrder());
        String hash = RowHasher.resultHash(columns, actual.stream().map(Row::hash).toList(),
                options.ignoreRowOrder());
        return new ComparisonOutcome(diff.isEmpty(), hash, diff,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
    }

    private static List<Row> rows(List<List<Object>> values, List<String> columns, int[] keys, boolean sort) {
        List<Row> rows = new ArrayList<>(values.size());
        for (var row : values) {
            String hash = RowHasher.hash(columns, row);
            // 分列保存复合键，避免分隔符或字符串 "null" 与空值发生碰撞。
            List<String> key = new ArrayList<>(keys.length);
            for (int index : keys) {
                Object value = row.get(index);
                key.add(value == null ? null : ValueEquality.cell(value));
            }
            rows.add(new Row(row, key, hash));
        }
        if (sort) {
            rows.sort((a, b) -> {
                for (int i = 0; i < keys.length; i++) {
                    int order = Comparator.nullsFirst(String::compareTo).compare(a.key.get(i), b.key.get(i));
                    if (order != 0) {
                        return order;
                    }
                }
                return a.hash.compareTo(b.hash);
            });
        }
        return rows;
    }

    private static final class Matching {
        private final List<Row> expected;
        private final List<Row> actual;
        private final double tolerance;
        private final int[] partner;
        private final int[] owner;

        Matching(List<Row> expected, List<Row> actual, double tolerance) {
            this.expected = expected;
            this.actual = actual;
            this.tolerance = tolerance;
            partner = new int[expected.size()];
            owner = new int[actual.size()];
            Arrays.fill(partner, -1);
            Arrays.fill(owner, -1);
        }

        private boolean equal(int i, int j) {
            Row left = expected.get(i);
            Row right = actual.get(j);
            if (!left.key.equals(right.key)) {
                return false;
            }
            for (int k = 0; k < left.values.size(); k++) {
                if (!ValueEquality.equal(left.values.get(k), right.values.get(k), tolerance)) {
                    return false;
                }
            }
            return true;
        }

        private void pair(int i, int j) {
            partner[i] = j;
            owner[j] = i;
        }

        void matchPositions() {
            for (int i = 0; i < Math.min(expected.size(), actual.size()); i++) {
                if (equal(i, i)) {
                    pair(i, i);
                }
            }
        }

        void matchUnordered() {
            Map<String, ArrayDeque<Integer>> exact = new HashMap<>();
            for (int j = 0; j < actual.size(); j++) {
                exact.computeIfAbsent(actual.get(j).hash, h -> new ArrayDeque<>()).add(j);
            }
            int matched = 0;
            for (int i = 0; i < expected.size(); i++) {
                var bucket = exact.get(expected.get(i).hash);
                if (bucket != null && !bucket.isEmpty() && equal(i, bucket.peek())) {
                    pair(i, bucket.remove());
                    matched++;
                }
            }
            if (matched == Math.min(expected.size(), actual.size())) {
                return;
            }

            // 浮点容差不具传递性。即使已有精确配对，也可能需要重新分配。
            Map<List<String>, List<Integer>> candidates = new HashMap<>();
            for (int j = 0; j < actual.size(); j++) {
                candidates.computeIfAbsent(actual.get(j).key, k -> new ArrayList<>()).add(j);
            }
            Map<List<String>, IntFunction<List<Integer>>> indexes = new HashMap<>();
            int[] visited = new int[actual.size()];
            int[] previous = new int[actual.size()];
            for (int i = 0; i < expected.size(); i++) {
                if (partner[i] < 0) {
                    var group = candidates.get(expected.get(i).key);
                    if (group != null) {
                        var index = indexes.computeIfAbsent(expected.get(i).key, k -> buildIndex(group));
                        augment(i, index, visited, previous);
                    }
                }
            }
        }

        /** 只对大组建立索引。选取样本中区分度较高的一列，不假定第一列是主键。 */
        private IntFunction<List<Integer>> buildIndex(List<Integer> group) {
            if (group.size() < 32 || tolerance >= 1) {
                return i -> group;
            }
            int best = -1;
            int distinct = 1;
            for (int k = 0; k < actual.get(group.getFirst()).values.size(); k++) {
                var sample = new HashSet<Object>();
                for (int j : group.subList(0, 32)) {
                    sample.add(actual.get(j).values.get(k));
                }
                if (sample.size() > distinct) {
                    best = k;
                    distinct = sample.size();
                }
            }
            if (best < 0) {
                return i -> group;
            }
            int column = best;
            IntFunction<Object> value = j -> actual.get(j).values.get(column);
            if (group.stream().noneMatch(j -> value.apply(j) instanceof Number)) {
                Map<String, List<Integer>> byText = new HashMap<>();
                for (int j : group) {
                    byText.computeIfAbsent(Normalizer.cell(value.apply(j)), key -> new ArrayList<>()).add(j);
                }
                return i -> {
                    Object left = expected.get(i).values.get(column);
                    String key = left == null ? null : Normalizer.text(left);
                    return byText.getOrDefault(key, List.of());
                };
            }
            if (!group.stream().allMatch(j -> finiteNumber(value.apply(j)))) {
                return i -> group;
            }
            var sorted = new ArrayList<>(group);
            sorted.sort(Comparator.comparing(j -> Normalizer.decimal((Number) value.apply(j))));
            return i -> {
                Object left = expected.get(i).values.get(column);
                if (!finiteNumber(left)) {
                    return group;
                }
                // 固定左值且 0 <= tolerance < 1 时，满足相对容差的有限数值构成连续区间。
                // 用原有判等函数定位区间两端，避免自行计算边界产生舍入误差。
                int from = bound(sorted, column, (Number) left, false);
                int to = bound(sorted, column, (Number) left, true);
                return sorted.subList(from, to);
            };
        }

        private static boolean finiteNumber(Object value) {
            return value instanceof Number n && !Normalizer.isInfinite(n) && !Normalizer.isNaN(n);
        }

        private int bound(List<Integer> sorted, int column, Number left, boolean upper) {
            int lo = 0;
            int hi = sorted.size();
            var center = Normalizer.decimal(left);
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                Number right = (Number) actual.get(sorted.get(mid)).values.get(column);
                boolean advance = ValueEquality.equal(left, right, tolerance)
                        ? upper : Normalizer.decimal(right).compareTo(center) < 0;
                if (advance) {
                    lo = mid + 1;
                } else {
                    hi = mid;
                }
            }
            return lo;
        }

        /** 广度优先寻找增广路，找到空位后反向重排，每个实际行最多使用一次。 */
        private void augment(int start, IntFunction<List<Integer>> candidates, int[] visited, int[] previous) {
            var queue = new ArrayDeque<Integer>();
            queue.add(start);
            while (!queue.isEmpty()) {
                int i = queue.remove();
                for (int j : candidates.apply(i)) {
                    if (visited[j] == start + 1 || !equal(i, j)) {
                        continue;
                    }
                    visited[j] = start + 1;
                    previous[j] = i;
                    if (owner[j] >= 0) {
                        queue.add(owner[j]);
                        continue;
                    }
                    int free = j;
                    while (free >= 0) {
                        int left = previous[free];
                        int old = partner[left];
                        pair(left, free);
                        free = old;
                    }
                    return;
                }
            }
        }

        Diff diff(List<String> columns, boolean keyed, boolean unordered) {
            var missing = differences(expected, partner);
            var extra = differences(actual, owner);
            List<FieldDiff> fields = new ArrayList<>();
            // 保留两侧行差集，另为同键行提供字段级解释。无键多行无法可靠推断对应关系。
            if (keyed || !unordered || (expected.size() == 1 && actual.size() == 1)) {
                Map<List<String>, ArrayDeque<Integer>> unmatched = new HashMap<>();
                for (int j = 0; j < actual.size(); j++) {
                    if (owner[j] < 0) {
                        unmatched.computeIfAbsent(actual.get(j).key, k -> new ArrayDeque<>()).add(j);
                    }
                }
                for (int i = 0; i < expected.size(); i++) {
                    if (partner[i] >= 0) {
                        continue;
                    }
                    Row left = expected.get(i);
                    var bucket = unmatched.get(left.key);
                    if (bucket == null || bucket.isEmpty()) {
                        continue;
                    }
                    Row right = actual.get(bucket.remove());
                    for (int k = 0; k < columns.size(); k++) {
                        Object a = left.values.get(k);
                        Object b = right.values.get(k);
                        if (!ValueEquality.equal(a, b, tolerance)) {
                            fields.add(new FieldDiff(i, columns.get(k), a, b));
                        }
                    }
                }
            }
            return new Diff(missing, extra, fields, expected.size(), actual.size());
        }

        private static List<RowDiff> differences(List<Row> rows, int[] matches) {
            Map<String, RowDiff> counts = new LinkedHashMap<>();
            for (int i = 0; i < rows.size(); i++) {
                if (matches[i] < 0) {
                    Row row = rows.get(i);
                    counts.merge(row.hash, new RowDiff(row.values, 1),
                            (a, b) -> new RowDiff(a.row(), a.count() + b.count()));
                }
            }
            return List.copyOf(counts.values());
        }
    }
}
