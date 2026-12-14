package com.example.datatrust.compare;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 跨引擎取值相等规则。比较引擎与差异视图共用，规则只有这一份。
 */
class ValueEqualityTest {

    @Test
    void treatsNullAsEqualOnlyToNull() {
        assertThat(ValueEquality.equal(null, null, 1e-6)).isTrue();
        assertThat(ValueEquality.equal(null, 0, 1e-6)).isFalse();
        assertThat(ValueEquality.equal("", null, 1e-6)).isFalse();
    }

    @Test
    void comparesNumbersWithRelativeTolerance() {
        assertThat(ValueEquality.equal(1, 1.0000001, 1e-6)).isTrue();
        assertThat(ValueEquality.equal(1000, 1000.0001, 1e-6)).isTrue();
        assertThat(ValueEquality.equal(1, 1.01, 1e-6)).isFalse();
        assertThat(ValueEquality.equal(new BigDecimal("2.50"), 2.5, 1e-6)).isTrue();
        assertThat(ValueEquality.equal(0, 1e-9, 1e-6)).isTrue();
    }

    @Test
    void treatsNegativeZeroAsZero() {
        assertThat(ValueEquality.equal(-0.0, 0.0, 1e-6)).isTrue();
    }

    @Test
    void keepsNaNApartFromRealNumbers() {
        assertThat(ValueEquality.equal(Double.NaN, Double.NaN, 1e-6)).isTrue();
        assertThat(ValueEquality.equal(Double.NaN, 1.0, 1e-6)).isFalse();
    }

    @Test
    void comparesTextAfterTrimmingAndLowercasing() {
        assertThat(ValueEquality.equal(" Harry ", "harry", 1e-6)).isTrue();
        assertThat(ValueEquality.equal("Harry", "Harry Potter", 1e-6)).isFalse();
        assertThat(ValueEquality.equal(2002L, 2002, 1e-6)).isTrue();
    }

    @Test
    void buildsAKeyFromTheDeclaredColumns() {
        List<String> columns = List.of("year", "entity_count");

        assertThat(ValueEquality.keyOf(List.of("year"), columns, List.of(1900, 3))).isEqualTo("1900");
        assertThat(ValueEquality.keyOf(List.of("year"), columns, List.of(1900.0, 3))).isEqualTo("1900");
        assertThat(ValueEquality.keyOf(List.of("year"), columns, java.util.Arrays.asList(null, 3)))
                .isEqualTo("null");
        assertThat(ValueEquality.keyOf(List.of(), columns, List.of(1900, 3))).isEmpty();
    }

    @Test
    void joinsCompositeKeysInTheDeclaredOrder() {
        List<String> columns = List.of("person1_id", "person2_id", "collaboration_count");

        assertThat(ValueEquality.keyOf(List.of("person2_id", "person1_id"), columns,
                List.of("nm1", "nm2", 4))).isEqualTo("nm2|nm1");
    }

    @Test
    void fallsBackToNullWhenAKeyColumnIsMissingFromTheRow() {
        assertThat(ValueEquality.keyOf(List.of("year"), List.of("year"), List.of())).isEqualTo("null");
        assertThat(ValueEquality.keyOf(List.of("year"), List.of("other"), List.of(1))).isEqualTo("null");
    }
}
