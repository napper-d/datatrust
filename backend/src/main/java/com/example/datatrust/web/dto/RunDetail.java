package com.example.datatrust.web.dto;

import java.util.Map;

/**
 * 运行详情：摘要 + 进度 + 结果计数。
 *
 * @param counts 结果状态 → 条数，例如 {@code {PASS: 12, FAIL: 2}}
 */
public record RunDetail(
        RunSummary run,
        ProgressView progress,
        Map<String, Integer> counts
) {
}
