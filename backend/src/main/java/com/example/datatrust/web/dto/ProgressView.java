package com.example.datatrust.web.dto;

import java.time.Instant;

/**
 * 运行进度视图。与 {@code RunProgress} 一致，但用字符串状态，避免前端依赖 Java 枚举名。
 */
public record ProgressView(
        String state,
        int completed,
        int total,
        Instant updatedAt
) {
}
