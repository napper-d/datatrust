package com.example.datatrust.executor.hive;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hive SQL 的两个纯函数工具：只读校验 + 命名参数渲染。
 *
 * <p>Hive SQL 文件使用 {@code {name}} 占位符（与 ETL R3 的 Spark SQL 一致）。
 * 参数值只来自 {@code suite.yaml} / {@code QueryRequest.parameters}，渲染时按字面量
 * 类型安全转义：数字必须是 Number，布尔是 true/false，字符串把反斜杠与单引号转义后
 * 放进单引号；null 或缺省的占位符（可空可选参数）渲染成 NULL。绝不把原始字符串直接拼进 SQL。
 */
final class HiveSql {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z_][A-Za-z0-9_]*)}");

    /** 只读查询里不应出现的 DML / DDL / 管理动词。 */
    private static final Set<String> FORBIDDEN = Set.of(
            "INSERT", "UPDATE", "DELETE", "DROP", "ALTER", "CREATE", "TRUNCATE", "MERGE",
            "GRANT", "REVOKE", "LOAD", "MSCK", "ANALYZE", "REPLACE", "IMPORT", "EXPORT",
            "SET", "RESET", "USE", "CALL", "KILL", "COMPACT", "CACHE", "UNCACHE", "REFRESH");

    private HiveSql() {
    }

    static String literal(Object value) {
        if (value == null) {
            return "NULL";
        }
        if (value instanceof Boolean flag) {
            return flag ? "true" : "false";
        }
        if (value instanceof BigDecimal decimal) {
            return decimal.toPlainString();
        }
        if (value instanceof BigInteger || value instanceof Byte || value instanceof Short
                || value instanceof Integer || value instanceof Long) {
            return value.toString();
        }
        if (value instanceof Float number) {
            if (!Float.isFinite(number)) {
                throw new IllegalArgumentException("Hive 参数不能是非有限浮点数：" + number);
            }
            return number.toString();
        }
        if (value instanceof Double number) {
            if (!Double.isFinite(number)) {
                throw new IllegalArgumentException("Hive 参数不能是非有限浮点数：" + number);
            }
            return number.toString();
        }
        if (value instanceof CharSequence || value instanceof Character || value instanceof Enum<?>) {
            String escaped = value.toString().replace("\\", "\\\\").replace("'", "\\'");
            return "'" + escaped + "'";
        }
        throw new IllegalArgumentException("不支持的 Hive 参数类型：" + value.getClass().getName());
    }

    static String render(String template, Map<String, Object> parameters) {
        if (template == null) {
            return "";
        }
        Map<String, Object> values = parameters == null ? Map.of() : parameters;
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder rendered = new StringBuilder(template.length() + 32);
        while (matcher.find()) {
            Object value = values.get(matcher.group(1));
            matcher.appendReplacement(rendered, Matcher.quoteReplacement(literal(value)));
        }
        matcher.appendTail(rendered);
        return rendered.toString();
    }

    /**
     * 校验是单条只读语句并返回去掉尾部分号的 SQL。
     *
     * <p>忽略注释与字符串/标识符里的分号；语句外只允许 SELECT / WITH 开头，且整条语句
     * 的词法单元里不能出现 DML / DDL 动词。Hive 没有可靠的只读连接模式，所以在执行前
     * 做这一层硬校验。
     */
    static String readOnlySingleStatement(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("查询正文为空");
        }
        String sql = raw.strip();
        List<String> tokens = new ArrayList<>();
        int length = sql.length();
        int i = 0;
        int endExclusive = length;
        while (i < length) {
            char c = sql.charAt(i);
            if (c == '-' && i + 1 < length && sql.charAt(i + 1) == '-') {
                i = skipLineComment(sql, i + 2);
                continue;
            }
            if (c == '/' && i + 1 < length && sql.charAt(i + 1) == '*') {
                int close = sql.indexOf("*/", i + 2);
                if (close < 0) {
                    throw new IllegalArgumentException("SQL 有未闭合的块注释");
                }
                i = close + 2;
                continue;
            }
            if (c == '\'' || c == '"' || c == '`') {
                i = skipQuoted(sql, i, c);
                continue;
            }
            if (c == ';') {
                if (!onlyWhitespaceOrComments(sql, i + 1)) {
                    throw new IllegalArgumentException("只允许单条只读查询，禁止多语句");
                }
                endExclusive = i;
                break;
            }
            if (Character.isLetter(c) || c == '_') {
                int start = i;
                i++;
                while (i < length && (Character.isLetterOrDigit(sql.charAt(i)) || sql.charAt(i) == '_')) {
                    i++;
                }
                tokens.add(sql.substring(start, i).toUpperCase(Locale.ROOT));
                continue;
            }
            i++;
        }
        if (tokens.isEmpty() || !(tokens.get(0).equals("SELECT") || tokens.get(0).equals("WITH"))) {
            throw new IllegalArgumentException("只允许只读查询（SELECT / WITH 开头）");
        }
        for (String token : tokens) {
            if (FORBIDDEN.contains(token)) {
                throw new IllegalArgumentException("只读查询里不允许出现 " + token);
            }
        }
        return sql.substring(0, endExclusive).strip();
    }

    private static int skipLineComment(String sql, int from) {
        int newline = sql.indexOf('\n', from);
        return newline < 0 ? sql.length() : newline + 1;
    }

    private static int skipQuoted(String sql, int start, char quote) {
        int i = start + 1;
        int length = sql.length();
        while (i < length) {
            char c = sql.charAt(i);
            if (c == '\\' && i + 1 < length) {
                i += 2;
                continue;
            }
            if (c == quote) {
                if (i + 1 < length && sql.charAt(i + 1) == quote) {
                    i += 2;
                    continue;
                }
                return i + 1;
            }
            i++;
        }
        throw new IllegalArgumentException("SQL 有未闭合的引号");
    }

    private static boolean onlyWhitespaceOrComments(String sql, int from) {
        int i = from;
        int length = sql.length();
        while (i < length) {
            char c = sql.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (c == '-' && i + 1 < length && sql.charAt(i + 1) == '-') {
                i = skipLineComment(sql, i + 2);
                continue;
            }
            if (c == '/' && i + 1 < length && sql.charAt(i + 1) == '*') {
                int close = sql.indexOf("*/", i + 2);
                if (close < 0) {
                    return false;
                }
                i = close + 2;
                continue;
            }
            return false;
        }
        return true;
    }
}
