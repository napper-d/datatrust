package com.example.datatrust.compare;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 跨引擎取值比较的唯一规则。
 *
 * <p>为什么单独抽出来：差异页要把 golden 与各引擎的行并排展示，并标出哪一格不同；
 * 如果页面自己写一套相等判断，就会出现「Gate 说 PASS、差异页说 MISMATCH」的自相矛盾。
 * 比较引擎（M2）与差异视图都调用这里，规则只有一份。
 *
 * <p>规则：
 * <ul>
 *   <li>{@code null} 只与 {@code null} 相等；</li>
 *   <li>数值按 {@code |a-b| <= tolerance * max(1, |a|, |b|)} 比较，{@code -0.0} 与 {@code 0.0} 相等；</li>
 *   <li>其余类型按 {@code String.valueOf} 去首尾空白后比较（Hive 的 {@code char} 补空格、
 *       Neo4j 的 {@code Long} 与 {@code Integer} 都靠这条收敛）。</li>
 * </ul>
 *
 * <p>纯函数，无数据库依赖。
 */
public final class ValueEquality {

    private static final MathContext MATH = MathContext.DECIMAL64;

    private ValueEquality() {
    }

    public static boolean equal(Object left, Object right, double tolerance) {
        if (left == null || right == null) {
            return left == null && right == null;
        }
        if (left instanceof Number a && right instanceof Number b) {
            return numbersEqual(a, b, tolerance);
        }
        if (left instanceof Boolean a && right instanceof Boolean b) {
            return a.equals(b);
        }
        return text(left).equals(text(right));
    }

    private static boolean numbersEqual(Number left, Number right, double tolerance) {
        if (isNaN(left) || isNaN(right)) {
            return isNaN(left) && isNaN(right);
        }
        BigDecimal a = decimal(left);
        BigDecimal b = decimal(right);
        if (a.compareTo(b) == 0) {
            return true;
        }
        BigDecimal gap = a.subtract(b).abs();
        BigDecimal scale = a.abs().max(b.abs()).max(BigDecimal.ONE);
        BigDecimal allowed = BigDecimal.valueOf(Math.max(tolerance, 0)).multiply(scale);
        return gap.compareTo(allowed) <= 0;
    }

    private static boolean isNaN(Number number) {
        if (number instanceof Double value) {
            return value.isNaN();
        }
        if (number instanceof Float value) {
            return value.isNaN();
        }
        return false;
    }

    /**
     * 行标识：按 {@code key} 列取值拼成字符串。
     *
     * <p>用于把不同引擎的同一行对齐。数值去掉多余的小数零（{@code 2002.0} 与 {@code 2002} 是同一行），
     * 字符串去首尾空白，{@code null} 写成 {@code "null"}。
     *
     * @param keyColumns {@code suite.yaml} 里声明的 key，顺序有意义
     * @param columns    该行的列名
     * @param row        该行的值
     */
    public static String keyOf(List<String> keyColumns, List<String> columns, List<Object> row) {
        if (keyColumns.isEmpty()) {
            return "";
        }
        List<String> parts = new ArrayList<>(keyColumns.size());
        for (String keyColumn : keyColumns) {
            int index = indexOf(columns, keyColumn);
            parts.add(index < 0 || index >= row.size() ? "null" : cell(row.get(index)));
        }
        return String.join("|", parts);
    }

    /** 单元格的规范文本：用于拼 key，也用于日志。 */
    public static String cell(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof Number number) {
            if (isNaN(number)) {
                return "NaN";
            }
            return decimal(number).stripTrailingZeros().toPlainString();
        }
        return String.valueOf(value).trim();
    }

    private static int indexOf(List<String> columns, String column) {
        for (int i = 0; i < columns.size(); i++) {
            if (columns.get(i).equalsIgnoreCase(column)) {
                return i;
            }
        }
        return -1;
    }

    private static BigDecimal decimal(Number number) {
        if (number instanceof BigDecimal value) {
            return value;
        }
        if (number instanceof Double || number instanceof Float) {
            double value = number.doubleValue();
            if (Double.isNaN(value) || Double.isInfinite(value)) {
                return BigDecimal.valueOf(value);
            }
            return new BigDecimal(number.toString(), MATH);
        }
        return new BigDecimal(number.toString(), MATH);
    }

    private static String text(Object value) {
        return String.valueOf(value).trim().toLowerCase(Locale.ROOT);
    }}
