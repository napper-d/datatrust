package com.example.datatrust.compare;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;

class ComparisonNormalizerTest {
    @Test
    void keepsNullDistinctFromTextAndZero() {
        assertThat(Normalizer.cell(null)).isNull();
        assertThat(Normalizer.cell(" NULL ")).isEqualTo("null");
        assertThat(Normalizer.cell(0)).isEqualTo("0");
    }

    @Test
    void stripsDecimalPaddingWithoutRounding() {
        assertThat(Normalizer.cell(new BigDecimal("2.5000"))).isEqualTo("2.5");
        assertThat(Normalizer.cell(1e-8)).isEqualTo("0.00000001");
    }

    @Test
    void preservesAdjacentLongsAtZeroTolerance() {
        assertThat(Normalizer.cell(Long.MAX_VALUE)).isEqualTo("9223372036854775807");
        assertThat(ValueEquality.equal(Long.MAX_VALUE, Long.MAX_VALUE - 1, 0)).isFalse();
    }

    @Test
    void normalizesSignedZero() {
        assertThat(Normalizer.cell(-0.0)).isEqualTo(Normalizer.cell(0.0));
    }

    @Test
    void preservesSpecialFloatingPointValues() {
        assertThat(Normalizer.cell(Float.NaN)).isEqualTo("NaN");
        assertThat(Normalizer.cell(Double.NEGATIVE_INFINITY)).isEqualTo("-Infinity");
        assertThat(ValueEquality.equal(Float.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, 0)).isTrue();
        assertThat(ValueEquality.equal(Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, 0)).isFalse();
        assertThat(ValueEquality.equal(Double.POSITIVE_INFINITY, new BigDecimal("1E400"), 0)).isFalse();
    }

    @Test
    void handlesTextAndBooleans() {
        assertThat(Normalizer.cell("  MOVIE  ")).isEqualTo("movie");
        assertThat(Normalizer.cell(true)).isEqualTo("true");
    }

    @Test
    void comparesOffsetTimesByInstant() {
        var time = OffsetDateTime.parse("2026-12-17T08:00:00+08:00");
        assertThat(Normalizer.cell(time.toZonedDateTime())).isEqualTo(Normalizer.cell(time.toInstant()));
        assertThat(ValueEquality.equal(time, time.toInstant(), 0)).isTrue();
    }

    @Test
    void preservesCaseInDisplayKeys() {
        assertThat(ValueEquality.cell(" A12 ")).isEqualTo("A12");
        assertThat(Normalizer.cell(" A12 ")).isEqualTo("a12");
    }

    @Test
    void alignsJdbcDateAndTimeWithJavaTime() {
        var date = java.sql.Date.valueOf("2026-12-17");
        var time = java.sql.Time.valueOf("08:15:00");
        assertThat(ValueEquality.equal(date, date.toLocalDate(), 0)).isTrue();
        assertThat(ValueEquality.equal(time, time.toLocalTime(), 0)).isTrue();
    }

    @Test
    void preservesLocalTimestampAndFraction() {
        var local = LocalDateTime.parse("2026-12-17T08:00:00.123456789");
        assertThat(Normalizer.cell(Timestamp.valueOf(local))).isEqualTo(Normalizer.cell(local));
        assertThat(Normalizer.cell(local)).doesNotEndWith("z");
    }
}
