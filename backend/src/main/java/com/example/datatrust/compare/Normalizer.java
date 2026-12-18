package com.example.datatrust.compare;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.Locale;

/** 生成精确哈希所需的值。容差比较留给 ValueEquality.equal。 */
final class Normalizer {
    private Normalizer() {}

    static String cell(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            if (isNaN(number) || isInfinite(number)) {
                return number.toString();
            }
            return decimal(number).stripTrailingZeros().toPlainString();
        }
        return text(value);
    }

    static boolean isInfinite(Number number) {
        return (number instanceof Double || number instanceof Float)
                && Double.isInfinite(number.doubleValue());
    }

    static boolean isNaN(Number number) {
        return (number instanceof Double || number instanceof Float)
                && Double.isNaN(number.doubleValue());
    }

    static BigDecimal decimal(Number number) {
        return number instanceof BigDecimal value ? value : new BigDecimal(number.toString());
    }

    static String text(Object value) {
        return temporal(value).toString().trim().toLowerCase(Locale.ROOT);
    }

    // 只有明确给出时区的值才能换算到 UTC。无时区的 JDBC 值保留本地时间。
    static Object temporal(Object value) {
        return switch (value) {
            case OffsetDateTime time -> time.toInstant();
            case ZonedDateTime time -> time.toInstant();
            case Timestamp time -> time.toLocalDateTime();
            case java.sql.Date date -> date.toLocalDate();
            case java.sql.Time time -> time.toLocalTime();
            default -> value;
        };
    }
}
