package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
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
@Schema(description = "运行摘要。passed/failed/error 与 engines 是实现项级；passedCases/failedCases/errorCases 是用例级")
public record RunSummary(
        @Schema(description = "运行 ID", example = "15")
        Long id,
        @Schema(description = "套件 ID", example = "1")
        Long suiteId,
        @Schema(description = "套件名", example = "movie-dw")
        String suiteName,
        @Schema(description = "运行状态：PENDING / RUNNING / SUCCESS / FAILED / CANCELLED", example = "SUCCESS")
        String status,
        @Schema(description = "触发方式：MANUAL / CI / CONTRACT_CHANGE", example = "MANUAL")
        String trigger,
        @Schema(description = "契约版本", example = "20261202")
        String contractVersion,
        @Schema(description = "被测系统构建标识", example = "local")
        String sutBuild,
        @Schema(description = "被测系统提交号", example = "2688ebd")
        String sutCommit,
        @Schema(description = "用例总数", example = "17")
        int totalCases,
        @Schema(description = "已完成用例数（全部实现项都有终态）", example = "17")
        int completedCases,
        @Schema(description = "最近一次 Gate 判定：PASS / WARN / BLOCK；尚未评估时省略", example = "PASS")
        String gate,
        @Schema(description = "实现项级：通过的实现项数（= test_result 中 PASS 的行数）", example = "33")
        int passed,
        @Schema(description = "实现项级：失败的实现项数", example = "0")
        int failed,
        @Schema(description = "实现项级：出错的实现项数", example = "0")
        int error,
        @Schema(description = "用例级：全部实现项均 PASS 的用例数", example = "17")
        int passedCases,
        @Schema(description = "用例级：任一实现项 FAIL 的用例数", example = "0")
        int failedCases,
        @Schema(description = "用例级：无 FAIL 但任一实现项 ERROR 的用例数", example = "0")
        int errorCases,
        @Schema(description = "本次运行涉及的引擎名列表", example = "[\"postgres\",\"hive\",\"neo4j\"]")
        List<String> engines,
        @Schema(description = "创建时间（UTC，ISO-8601）", example = "2026-12-23T08:00:00Z")
        Instant createdAt,
        @Schema(description = "开始执行时间（UTC，ISO-8601）；尚未开始时省略", example = "2026-12-23T08:00:01Z")
        Instant startedAt,
        @Schema(description = "结束时间（UTC，ISO-8601）；未结束时省略", example = "2026-12-23T08:00:20Z")
        Instant finishedAt
) {
}
