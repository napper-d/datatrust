package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 一条用例在一个引擎上的结果。{@code caseId} / {@code engine} 已由服务层解析成可读值。
 */
public record RunResultView(
        @Schema(description = "结果记录 ID", example = "42")
        Long id,
        @Schema(description = "套件中的查询用例 ID", example = "B01")
        String caseId,
        @Schema(description = "执行引擎标识", example = "postgres")
        String engine,
        @Schema(description = "PASS 通过，FAIL 与 golden 存在差异，ERROR 执行出错，SKIPPED 跳过", example = "FAIL")
        String status,
        @Schema(description = "判定层。CONFORMANCE 表示按 golden 验收", example = "CONFORMANCE")
        String layer,
        @Schema(description = "实际返回的行数", example = "120")
        Integer rowCount,
        @Schema(description = "查询耗时，单位为毫秒", example = "7")
        Long elapsedMs,
        @Schema(description = "本次验收使用的 golden 版本", example = "20261202-sample")
        String goldenVersion,
        @Schema(description = "证据来源。LIVE 为现场执行，RECORDED 为录制回放，SYNTHETIC 为合成数据", example = "LIVE")
        String evidenceSource,
        @Schema(description = "结果超过行数上限时为 true", example = "false")
        boolean truncated,
        @Schema(description = "执行出错或跳过时的原因", example = "查询超时")
        String errorMessage
) {
}
