package com.example.datatrust.compare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class ComparisonEngineTest {
    private final ComparisonEngineImpl engine = new ComparisonEngineImpl();

    private static List<Object> row(Object... cells) {
        return Arrays.asList(cells);
    }

    private ComparisonOutcome compare(List<List<Object>> left, List<List<Object>> right) {
        return engine.compare(new ComparisonInput("sample", List.of("value"), left, right, null));
    }

    private ComparisonOutcome keyed(List<List<Object>> left, List<List<Object>> right) {
        return engine.compare(new ComparisonInput("B01", List.of("year", "entity_count"),
                left, right, null), List.of("year"));
    }

    @Test
    void emptyResultsMatch() {
        var result = compare(List.of(), List.of());
        assertThat(result.pass()).isTrue();
        assertThat(result.diff().isEmpty()).isTrue();
        assertThat(result.resultHash()).matches("[0-9a-f]{64}");
    }

    @Test
    void comparesNullCellsWithoutReplacingThem() {
        var rows = List.of(row((Object) null));
        assertThat(compare(rows, rows).pass()).isTrue();
        var diff = compare(rows, List.of(row(0))).diff();
        assertThat(diff.mismatched()).containsExactly(new FieldDiff(0, "value", null, 0));
        assertThat(diff.missing().getFirst().row().getFirst()).isNull();
    }

    @Test
    void comparesSignedZeroAndNaN() {
        assertThat(compare(List.of(row(-0.0), row(Double.NaN)),
                List.of(row(Float.NaN), row(0))).pass()).isTrue();
        assertThat(compare(List.of(row(Double.NaN)), List.of(row(0))).pass()).isFalse();
    }

    @Test
    void verifiesToleranceEvenWhenFingerprintsDiffer() {
        assertThat(compare(List.of(row(0.1 + 0.2)), List.of(row(0.3))).pass()).isTrue();
        assertThat(compare(List.of(row(0)), List.of(row(1e-6))).pass()).isTrue();
        assertThat(compare(List.of(row(0)), List.of(row(1.01e-6))).pass()).isFalse();
        assertThat(compare(List.of(row(1000)), List.of(row(1000.0009))).pass()).isTrue();
    }

    @Test
    void reassignsExactMatchWhenOnlyOneOtherPairingWorks() {
        // 0 与 0 先配对，但 0.0000009 只能匹配 0。必须把前一对拆开。
        var left = List.of(row(0), row(9e-7));
        var right = List.of(row(0), row(-9e-7));
        assertThat(compare(left, right).pass()).isTrue();
        assertThat(compare(right.reversed(), left).pass()).isTrue();
    }

    @Test
    void comparesRowsIndependentOfOrderAndKeepsHashStable() {
        var rows = List.of(row("A"), row("B"), row("A"));
        var result = compare(rows, rows.reversed().subList(1, 3));
        assertThat(result.pass()).isFalse();
        var permuted = compare(rows, List.of(row(" b "), row("A"), row("a")));
        assertThat(permuted.pass()).isTrue();
        assertThat(permuted.resultHash()).isEqualTo(compare(rows, rows).resultHash())
                .isNotEqualTo(result.resultHash());
    }

    @Test
    void honorsPositionalMode() {
        var rows = List.of(row("A"), row("B"));
        var options = new CompareOptions(0, false, true, NullPolicy.NULL_AS_VALUE);
        var changed = engine.compare(new ComparisonInput("x", List.of("id"), rows, rows.reversed(), options));
        var same = engine.compare(new ComparisonInput("x", List.of("id"), rows, rows, options));
        assertThat(changed.pass()).isFalse();
        assertThat(changed.diff().mismatched()).hasSize(2);
        assertThat(changed.resultHash()).isNotEqualTo(same.resultHash());
    }

    @Test
    void countsMissingAndExtraDuplicates() {
        var result = compare(List.of(row(1), row(1), row(2)), List.of(row(1), row(2), row(2)));
        assertThat(result.pass()).isFalse();
        assertThat(result.diff().missing()).containsExactly(new RowDiff(row(1), 1));
        assertThat(result.diff().extra()).containsExactly(new RowDiff(row(2), 1));
        assertThat(result.diff().mismatched()).isEmpty();
    }

    @Test
    void aggregatesRepeatedSurplusWithoutReusingRows() {
        var result = compare(List.of(row(1)), List.of(row(1), row(1), row(1)));
        assertThat(result.diff().extra()).containsExactly(new RowDiff(row(1), 2));
        assertThat(result.diff().expectedRows()).isEqualTo(1);
        assertThat(result.diff().actualRows()).isEqualTo(3);
    }

    @Test
    void identifiesChangedFieldAtSortedExpectedIndex() {
        var left = List.of(row(2002, 71), row(2000, 120), row(2001, 150));
        var right = List.of(row(2001.0, 148), row(2000, 120));
        var result = keyed(left, right);
        assertThat(result.pass()).isFalse();
        assertThat(result.diff().mismatched()).containsExactly(new FieldDiff(1, "entity_count", 150, 148));
        assertThat(result.diff().missing()).contains(new RowDiff(row(2002, 71), 1));
        assertThat(keyed(left.reversed(), right.reversed()).diff()).isEqualTo(result.diff());
    }

    @Test
    void keepsCompositeKeyBoundariesAndOriginalFieldValues() {
        var input = new ComparisonInput("B09", List.of("first", "second", "name"),
                List.of(row("a|b", "c", " Original "), row("a", "b|c", "x")),
                List.of(row("a", "b|c", "x"), row("a|b", "c", "new")), null);
        var result = engine.compare(input, List.of("first", "second"));
        assertThat(result.diff().mismatched()).containsExactly(new FieldDiff(1, "name", " Original ", "new"));
    }

    @Test
    void neverAppliesNumericToleranceToDistinctIdentifiers() {
        var result = keyed(List.of(row(1000000, 1)), List.of(row(1000001, 1)));
        assertThat(result.pass()).isFalse();
        assertThat(result.diff().mismatched()).isEmpty();
    }

    @Test
    void rejectsMissingKeyAndMalformedRows() {
        var input = new ComparisonInput("B01", List.of("year"), List.of(), List.of(), null);
        assertThatThrownBy(() -> engine.compare(input, List.of("id"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> compare(List.of(row(1, 2)), List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void comparesTenThousandShuffledRows() {
        List<List<Object>> rows = new ArrayList<>();
        for (int i = 0; i < 10_000; i++) {
            rows.add(row(i, i % 100));
        }
        var shuffled = new ArrayList<>(rows);
        Collections.shuffle(shuffled, new java.util.Random(42));
        var result = keyed(rows, shuffled);
        assertThat(result.pass()).isTrue();
        System.out.println("10,000 keyed shuffled rows: " + result.elapsedMs() + " ms");
    }
}
