package com.example.datatrust.web.dto;

import java.time.Instant;

/** 问题状态流转记录，按时间正序返回。 */
public record IssueEventView(
        Long id,
        String fromStatus,
        String toStatus,
        String actor,
        String note,
        Instant createdAt
) {
}
