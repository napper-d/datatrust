package com.example.datatrust.web.dto;

import com.example.datatrust.gate.GateReason;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 一次运行的 Gate 结论，供 UI 与报告直接展示。
 *
 * <p>{@code decision} 才是判定；{@code score} 与 {@code label} 只用于展示。
 *
 * @param counts      按严重级别统计的判定理由数（BLOCKER / WARNING）
 * @param conformance 查询一致性层：通过的结果数 / 结果总数
 * @param reliability 数据可靠性层：通过的断言数 / 断言总数
 */
@Schema(description = "一次运行的 Gate 结论。decision 才是判定；score 与 label 仅用于展示")
public record GateView(
        @Schema(description = "运行 ID", example = "15")
        long runId,
        @Schema(description = "判定结果：PASS（全部通过）/ WARN（仅 ACCEPTED 豁免或 RECORDED 证据）/ BLOCK（任一阻断理由）",
                example = "PASS")
        String decision,
        @Schema(description = "展示用评分 0–100，不参与判定", example = "100")
        int score,
        @Schema(description = "展示用中文标签：通过 / 警告 / 阻断", example = "通过")
        String label,
        @Schema(description = "判定时间（UTC，ISO-8601）", example = "2026-12-23T09:00:20Z")
        Instant decidedAt,
        @Schema(description = "判定理由列表；PASS 时为空数组")
        List<GateReason> reasons,
        @Schema(description = "本次判定使用的策略快照，来自 gate 策略配置")
        Map<String, Object> policy,
        @Schema(description = "按严重级别统计的理由数：BLOCKER / WARNING", example = "{\"BLOCKER\":0,\"WARNING\":0}")
        Map<String, Integer> counts,
        @Schema(description = "查询一致性层：通过的结果数 / 结果总数（实现项级）")
        LayerScore conformance,
        @Schema(description = "数据可靠性层：通过的断言数 / 断言总数")
        LayerScore reliability
) {

    @Schema(description = "一层的通过数与总数")
    public record LayerScore(
            @Schema(description = "通过数", example = "33") int passed,
            @Schema(description = "总数", example = "33") int total) {
    }
}
