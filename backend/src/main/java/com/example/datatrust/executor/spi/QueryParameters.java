package com.example.datatrust.executor.spi;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 通用可选参数绑定：扫描查询正文里出现但 YAML 未给出的命名参数，统一补 {@code null}。
 *
 * <p>很多用例有「可选筛选条件」（例如按人名、类型过滤），在 {@code suite.yaml} 里不写就是不过滤。
 * 数据库驱动要求 SQL / Cypher 中出现的每个参数都必须有绑定值，否则直接报错；平台在这里统一补齐，
 * 执行器不再按 caseId 硬编码参数名。
 *
 * <p>扫描时跳过字符串字面量、注释与转义语法：
 * <ul>
 *   <li>SQL：{@code :name}，跳过 {@code '...'}、{@code "..."}、{@code --}、{@code /* *\/}、{@code $$...$$}
 *       与 PostgreSQL 类型转换 {@code ::type}；</li>
 *   <li>Cypher：{@code $name}，跳过 {@code '...'}、{@code "..."}、反引号标识符、{@code //} 与 {@code /* *\/}。</li>
 * </ul>
 */
public final class QueryParameters {

    private QueryParameters() {
    }

    /** 返回补齐了缺失 {@code :name} 参数（值为 null）的新 Map，保持已有参数及其顺序。 */
    public static Map<String, Object> sql(String body, Map<String, Object> supplied) {
        Map<String, Object> result = copy(supplied);
        if (body == null || body.isEmpty()) {
            return result;
        }
        int length = body.length();
        int i = 0;
        while (i < length) {
            char c = body.charAt(i);
            if (c == '\'') {
                i = skipQuoted(body, i, '\'', false);
                continue;
            }
            if (c == '"') {
                i = skipQuoted(body, i, '"', false);
                continue;
            }
            if (c == '-' && i + 1 < length && body.charAt(i + 1) == '-') {
                i = skipLineComment(body, i + 2);
                continue;
            }
            if (c == '/' && i + 1 < length && body.charAt(i + 1) == '*') {
                i = skipBlockComment(body, i + 2);
                continue;
            }
            if (c == '$') {
                int after = skipDollarQuoted(body, i);
                if (after > i) {
                    i = after;
                    continue;
                }
            }
            if (c == ':' && i + 1 < length
                    && body.charAt(i + 1) != ':'
                    && (i == 0 || body.charAt(i - 1) != ':')
                    && isIdentifierStart(body.charAt(i + 1))) {
                int end = i + 2;
                while (end < length && isIdentifierPart(body.charAt(end))) {
                    end++;
                }
                result.putIfAbsent(body.substring(i + 1, end), null);
                i = end;
                continue;
            }
            i++;
        }
        return result;
    }

    /** 返回补齐了缺失 {@code $name} 参数（值为 null）的新 Map，保持已有参数及其顺序。 */
    public static Map<String, Object> cypher(String body, Map<String, Object> supplied) {
        Map<String, Object> result = copy(supplied);
        if (body == null || body.isEmpty()) {
            return result;
        }
        int length = body.length();
        int i = 0;
        while (i < length) {
            char c = body.charAt(i);
            if (c == '\'') {
                i = skipQuoted(body, i, '\'', true);
                continue;
            }
            if (c == '"') {
                i = skipQuoted(body, i, '"', true);
                continue;
            }
            if (c == '`') {
                i = skipQuoted(body, i, '`', true);
                continue;
            }
            if (c == '/' && i + 1 < length && body.charAt(i + 1) == '/') {
                i = skipLineComment(body, i + 2);
                continue;
            }
            if (c == '/' && i + 1 < length && body.charAt(i + 1) == '*') {
                i = skipBlockComment(body, i + 2);
                continue;
            }
            if (c == '$' && i + 1 < length && isIdentifierStart(body.charAt(i + 1))) {
                int end = i + 2;
                while (end < length && isIdentifierPart(body.charAt(end))) {
                    end++;
                }
                result.putIfAbsent(body.substring(i + 1, end), null);
                i = end;
                continue;
            }
            i++;
        }
        return result;
    }

    private static Map<String, Object> copy(Map<String, Object> supplied) {
        return supplied == null ? new LinkedHashMap<>() : new LinkedHashMap<>(supplied);
    }

    private static int skipQuoted(String body, int start, char quote, boolean backslashEscapes) {
        int length = body.length();
        int i = start + 1;
        while (i < length) {
            char c = body.charAt(i);
            if (backslashEscapes && c == '\\' && i + 1 < length) {
                i += 2;
                continue;
            }
            if (c == quote) {
                if (i + 1 < length && body.charAt(i + 1) == quote) {
                    i += 2;
                    continue;
                }
                return i + 1;
            }
            i++;
        }
        return length;
    }

    private static int skipLineComment(String body, int start) {
        int newline = body.indexOf('\n', start);
        return newline < 0 ? body.length() : newline + 1;
    }

    private static int skipBlockComment(String body, int start) {
        int end = body.indexOf("*/", start);
        return end < 0 ? body.length() : end + 2;
    }

    /** PostgreSQL dollar-quoted string：{@code $$...$$} 或 {@code $tag$...$tag$}。不是则返回原位置。 */
    private static int skipDollarQuoted(String body, int start) {
        int length = body.length();
        int tagEnd = start + 1;
        if (tagEnd < length && body.charAt(tagEnd) == '$') {
            String tag = "$$";
            int close = body.indexOf(tag, start + 2);
            return close < 0 ? length : close + 2;
        }
        if (tagEnd >= length || !isIdentifierStart(body.charAt(tagEnd))) {
            return start;
        }
        while (tagEnd < length && isIdentifierPart(body.charAt(tagEnd))) {
            tagEnd++;
        }
        if (tagEnd >= length || body.charAt(tagEnd) != '$') {
            return start;
        }
        String tag = body.substring(start, tagEnd + 1);
        int close = body.indexOf(tag, tagEnd + 1);
        return close < 0 ? length : close + tag.length();
    }

    private static boolean isIdentifierStart(char c) {
        return Character.isLetter(c) || c == '_';
    }

    private static boolean isIdentifierPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }
}
