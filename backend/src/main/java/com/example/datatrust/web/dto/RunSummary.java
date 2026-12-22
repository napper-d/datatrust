package com.example.datatrust.web.dto;

import java.time.Instant;
import java.util.List;

/**
 * 运行摘要，用于列表与创建后的响应。
 *
 * <p>{@code gate} 为最近一次 Gate 结论，未评估时为 {@code null}；
 * {@code passed/failed/error} 与 {@code engines} 按查询实现项（{@code test_result} 行）汇总；
 * {@code passedCases/failedCases/errorCases} 按契约用例汇总：一条用例的全部实现项均为 {@code PASS}
 * 才算通过，任一实现项 {@code FAIL} 记失败，否则任一 {@code ERROR} 记错误。运行列表不需要再逐条查详情。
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
        int passedCases,
        int failedCases,
        int errorCases,
        List<String> engines,
        Instant createdAt,
        Instant startedAt,
        Instant finishedAt
) {
}
