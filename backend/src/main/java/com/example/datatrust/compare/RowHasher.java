package com.example.datatrust.compare;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/** 对已按契约列顺序对齐的单行生成 SHA-256。每次调用独立，供并发任务使用。 */
final class RowHasher {
    private RowHasher() {}

    static String hash(List<String> columns, List<?> row) {
        if (columns.size() != row.size()) {
            throw new IllegalArgumentException("列数与行宽不一致");
        }
        MessageDigest digest = sha256();
        for (int i = 0; i < columns.size(); i++) {
            append(digest, columns.get(i));
            Object value = row.get(i);
            // 数字 1.0 与文本 "1" 的规范文本相同，但不能据此认定两者相等。
            digest.update((byte) (value instanceof Number ? 1 : 0));
            append(digest, Normalizer.cell(value));
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    /** 每个行指纹都参与摘要，保留重复次数。空结果也包含列定义。 */
    static String resultHash(List<String> columns, List<String> hashes, boolean ignoreOrder) {
        MessageDigest digest = sha256();
        append(digest, Integer.toString(columns.size()));
        columns.forEach(column -> append(digest, column));
        var stream = hashes.stream();
        (ignoreOrder ? stream.sorted() : stream).forEach(hash -> append(digest, hash));
        return HexFormat.of().formatHex(digest.digest());
    }

    // 以 UTF-8 字节数划定边界，-1 表示 SQL NULL。值内可包含任意分隔符。
    private static void append(MessageDigest digest, String text) {
        byte[] bytes = text == null ? null : text.getBytes(StandardCharsets.UTF_8);
        int length = bytes == null ? -1 : bytes.length;
        for (int shift = 24; shift >= 0; shift -= 8) {
            digest.update((byte) (length >>> shift));
        }
        if (bytes != null) {
            digest.update(bytes);
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JDK 缺少 SHA-256", e);
        }
    }
}
