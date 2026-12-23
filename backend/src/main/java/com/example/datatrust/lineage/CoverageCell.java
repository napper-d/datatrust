package com.example.datatrust.lineage;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 覆盖矩阵中的一个格子：某条契约在某引擎上是否有实现、最近结果如何。
 *
 * @param covered  是否有实现
 * @param status   最近一次结果状态；未实现时为 {@code MISSING}
 * @param resultId 最近一次结果 ID，可为 null
 */
public record CoverageCell(
        @Schema(description = "套件是否为该契约声明了此引擎的实现，与执行是否通过无关", example = "true")
        boolean covered,
        @Schema(description = "最近结果状态。未声明为 MISSING，已声明但无结果为 PENDING", example = "PASS")
        String status,
        @Schema(description = "最近一次测试结果的 ID，尚无结果时省略", example = "42")
        Long resultId
) {
}
