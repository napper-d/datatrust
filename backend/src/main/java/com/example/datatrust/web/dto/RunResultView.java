package com.example.datatrust.web.dto;

/**
 * 一条用例在一个引擎上的结果。{@code caseId} / {@code engine} 已由服务层解析成可读值。
 */
public record RunResultView(
        Long id,
        String caseId,
        String engine,
        String status,
        String layer,
        Integer rowCount,
        Long elapsedMs,
        String goldenVersion,
        String evidenceSource,
        boolean truncated,
        String errorMessage
) {
}
