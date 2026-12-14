package com.example.datatrust.suite;

/**
 * 一条「用例 × 引擎」执行完的结果摘要，供编排层更新进度与日志。
 *
 * @param status {@code PASS} / {@code FAIL} / {@code ERROR} / {@code SKIPPED}
 */
public record CaseOutcome(
        String caseId,
        String engine,
        String status,
        Integer rowCount,
        Long elapsedMs,
        String evidenceSource,
        String message
) {

    public boolean passed() {
        return "PASS".equals(status);
    }
}
