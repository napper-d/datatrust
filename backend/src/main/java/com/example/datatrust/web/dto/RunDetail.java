package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;

/**
 * 运行详情：摘要 + 进度 + 结果计数。
 *
 * @param counts 结果状态 → 条数，例如 {@code {PASS: 12, FAIL: 2}}
 */
@Schema(description = "运行详情：摘要 + 进度 + 各结果状态计数")
public record RunDetail(
        @Schema(description = "运行摘要")
        RunSummary run,
        @Schema(description = "运行进度")
        ProgressView progress,
        @Schema(description = "结果状态 → 条数，固定包含 PASS / FAIL / ERROR / SKIPPED / PENDING / RUNNING 六个键",
                example = "{\"PASS\":33,\"FAIL\":0,\"ERROR\":0,\"SKIPPED\":0,\"PENDING\":0,\"RUNNING\":0}")
        Map<String, Integer> counts
) {
}
