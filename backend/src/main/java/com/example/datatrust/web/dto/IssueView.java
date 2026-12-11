package com.example.datatrust.web.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;

/** 问题台账视图。{@code detail} 原样返回 JSON，前端按需渲染。 */
public record IssueView(
        Long id,
        String caseId,
        String engine,
        String severity,
        String status,
        String title,
        String contractVersion,
        Long firstSeenRun,
        Long lastSeenRun,
        Instant createdAt,
        Instant updatedAt,
        JsonNode detail
) {
}
