package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * 运行进度视图。与 {@code RunProgress} 一致，但用字符串状态，避免前端依赖 Java 枚举名。
 */
@Schema(description = "运行进度")
public record ProgressView(
        @Schema(description = "状态：PENDING / RUNNING / SUCCESS / FAILED / CANCELLED", example = "SUCCESS")
        String state,
        @Schema(description = "已完成的用例数", example = "17")
        int completed,
        @Schema(description = "用例总数", example = "17")
        int total,
        @Schema(description = "进度最近更新时间（UTC，ISO-8601）", example = "2026-12-23T08:00:20Z")
        Instant updatedAt
) {
}
