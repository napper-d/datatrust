package com.example.datatrust.compare;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class ComparisonIndexTest {
    private final ComparisonEngineImpl engine = new ComparisonEngineImpl();

    @Test
    void matchesExhaustiveSearchOnSmallAmbiguousGroups() {
        var random = new Random(42);
        for (double tolerance : List.of(0.0, 1e-6, 0.1, 0.9)) {
            for (int sample = 0; sample < 50; sample++) {
                double center = List.of(-100.0, -1.0, 0.0, 1.0, 100.0).get(sample % 5);
                double step = Math.max(1e-6, tolerance) * Math.max(1, Math.abs(center)) / 2;
                var left = new ArrayList<List<Object>>();
                var right = new ArrayList<List<Object>>();
                for (int i = 0; i < 5; i++) {
                    left.add(List.of(center + step * (random.nextInt(9) - 4)));
                    right.add(List.of(center + step * (random.nextInt(9) - 4)));
                }
                int matched = maxPairs(left, right, 0, 0, tolerance);
                // 添加与小组互不匹配的精确对，确保回退匹配走大组索引。
                for (int i = 0; i < 32; i++) {
                    left.add(List.of(100000 + i));
                    right.add(List.of(100000 + i));
                }
                var options = new CompareOptions(tolerance, true, true, null);
                var result = engine.compare(new ComparisonInput("test", List.of("x"), left, right, options));
                int missing = result.diff().missing().stream().mapToInt(RowDiff::count).sum();
                int extra = result.diff().extra().stream().mapToInt(RowDiff::count).sum();
                assertThat(missing).as("center=%s sample=%s tolerance=%s", center, sample, tolerance)
                        .isEqualTo(5 - matched);
                assertThat(extra).isEqualTo(missing);
            }
        }
    }

    private int maxPairs(List<List<Object>> left, List<List<Object>> right, int row, int used, double tolerance) {
        if (row == left.size()) {
            return 0;
        }
        int best = maxPairs(left, right, row + 1, used, tolerance);
        for (int j = 0; j < right.size(); j++) {
            if ((used & (1 << j)) == 0 && ValueEquality.equal(left.get(row).getFirst(), right.get(j).getFirst(), tolerance)) {
                best = Math.max(best, 1 + maxPairs(left, right, row + 1, used | (1 << j), tolerance));
            }
        }
        return best;
    }

    @Test
    void indexesTextWithNullsAndRechecksAllOtherColumns() {
        var left = new ArrayList<List<Object>>();
        var right = new ArrayList<List<Object>>();
        for (int i = 0; i < 64; i++) {
            left.add(java.util.Arrays.asList(i == 0 ? null : " Title " + i, 1));
            right.add(java.util.Arrays.asList(i == 0 ? null : "title " + i, 1.0000001));
        }
        var columns = List.of("title", "score");
        assertThat(engine.compare(new ComparisonInput("t", columns, left, right, null)).pass()).isTrue();
        right.set(0, List.of("null", 1));
        assertThat(engine.compare(new ComparisonInput("t", columns, left, right, null)).pass()).isFalse();
    }

    @Test
    void supportsRepeatedKeysAndMixedNumericRepresentations() {
        var left = new ArrayList<List<Object>>();
        var right = new ArrayList<List<Object>>();
        for (int i = 0; i < 64; i++) {
            left.add(List.of("group", i));
            right.add(List.of("group", i + 0.0000001));
        }
        right.set(0, List.of("group", "0"));
        var input = new ComparisonInput("t", List.of("k", "x"), left, right.reversed(), null);
        assertThat(engine.compare(input, List.of("k")).pass()).isTrue();
    }
}
