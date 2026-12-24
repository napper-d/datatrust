package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** 问题状态流转记录，按时间正序返回。 */
@Schema(description = "问题状态流转事件（人工登记、人工流转、自动建单/自动关闭）")
public record IssueEventView(
        @Schema(description = "事件 ID", example = "21")
        Long id,
        @Schema(description = "流转前状态；首次登记事件没有此字段", example = "OPEN")
        String fromStatus,
        @Schema(description = "流转后状态：OPEN / FIXING / CLOSED / ACCEPTED", example = "FIXING")
        String toStatus,
        @Schema(description = "操作者；系统自动动作记为 system，未指定时为 unknown", example = "M1")
        String actor,
        @Schema(description = "备注或流转理由", example = "开始排查")
        String note,
        @Schema(description = "事件时间（UTC，ISO-8601）", example = "2026-12-23T09:20:00Z")
        Instant createdAt
) {
}
