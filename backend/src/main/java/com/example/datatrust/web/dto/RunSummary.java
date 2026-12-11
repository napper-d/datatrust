package com.example.datatrust.web.dto;

import java.time.Instant;

/** 运行摘要，用于列表与创建后的响应。 */
public record RunSummary(
        Long id,
        Long suiteId,
        String status,
        String trigger,
        String contractVersion,
        String sutBuild,
        String sutCommit,
        int totalCases,
        int completedCases,
        Instant createdAt,
        Instant startedAt,
        Instant finishedAt
) {
}
