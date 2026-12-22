package com.example.datatrust.web.dto;

import java.time.Instant;
import java.util.List;

/**
 * 运行摘要，用于列表与创建后的响应。
 *
 * <p>{@code gate} 为最近一次 Gate 结论，未评估时为 {@code null}；
 * {@code passed/failed/error} 与 {@code engines} 由结果行汇总，列表页不需要再逐条查详情。
 */
public record RunSummary(
        Long id,
        Long suiteId,
        String suiteName,
        String status,
        String trigger,
        String contractVersion,
        String sutBuild,
        String sutCommit,
        int totalCases,
        int completedCases,
        String gate,
        int passed,
        int failed,
        int error,
        List<String> engines,
        Instant createdAt,
        Instant startedAt,
        Instant finishedAt,
        String focusedCase
) {
}
