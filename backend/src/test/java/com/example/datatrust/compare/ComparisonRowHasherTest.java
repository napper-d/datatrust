package com.example.datatrust.compare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class ComparisonRowHasherTest {
    private static final List<String> COLUMNS = List.of("year", "title");

    @Test
    void normalizesNumbersAndTextBeforeHashing() {
        String hash = RowHasher.hash(COLUMNS, List.of(2002, "  电影 A  "));
        assertThat(hash).matches("[0-9a-f]{64}")
                .isEqualTo(RowHasher.hash(COLUMNS, List.of(2002.0, "电影 a")));
    }

    @Test
    void includesColumnOrderEvenWhenCellsAreIdentical() {
        var row = List.of(1, 1);
        assertThat(RowHasher.hash(COLUMNS, row)).isNotEqualTo(RowHasher.hash(COLUMNS.reversed(), row));
    }

    @Test
    void separatesNullEmptyAndLiteralNull() {
        assertThat(List.of(RowHasher.hash(COLUMNS, Arrays.asList(1, null)),
                RowHasher.hash(COLUMNS, List.of(1, "")),
                RowHasher.hash(COLUMNS, List.of(1, "null")))).doesNotHaveDuplicates();
    }

    @Test
    void preservesBoundariesWithEmbeddedDelimiters() {
        assertThat(RowHasher.hash(COLUMNS, List.of("a|b", "c")))
                .isNotEqualTo(RowHasher.hash(COLUMNS, List.of("a", "b|c")));
    }

    @Test
    void distinguishesTextFromCanonicalNumericValues() {
        var column = List.of("id");
        assertThat(RowHasher.hash(column, List.of(1.0))).isNotEqualTo(RowHasher.hash(column, List.of("1")));
    }

    @Test
    void rejectsWrongWidth() {
        assertThatThrownBy(() -> RowHasher.hash(COLUMNS, List.of(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void differentHashesCanStillMatchWithinTolerance() {
        double sum = 0.1 + 0.2;
        var column = List.of("amount");
        assertThat(RowHasher.hash(column, List.of(sum))).isNotEqualTo(RowHasher.hash(column, List.of(0.3)));
        assertThat(ValueEquality.equal(sum, 0.3, 1e-6)).isTrue();
    }
}
