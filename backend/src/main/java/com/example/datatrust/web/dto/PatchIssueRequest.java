package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 问题状态流转请求。
 *
 * @param status 目标状态：OPEN / FIXING / CLOSED / ACCEPTED
 * @param actor  操作者，写入 {@code issue_event.actor}
 * @param note   流转理由，写入 {@code issue_event.note}
 */
@Schema(description = "问题状态流转请求；目标状态与当前相同视为幂等，不写事件")
public record PatchIssueRequest(
        @Schema(description = "目标状态：OPEN / FIXING / CLOSED / ACCEPTED；必填", example = "FIXING")
        String status,
        @Schema(description = "操作者，写入流转事件；省略时为 unknown", example = "M1")
        String actor,
        @Schema(description = "流转理由或备注", example = "开始排查")
        String note
) {
}
