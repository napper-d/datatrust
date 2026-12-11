package com.example.datatrust.web.dto;

import com.example.datatrust.gate.GateReason;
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
public record GateView(
        long runId,
        String decision,
        int score,
        String label,
        Instant decidedAt,
        List<GateReason> reasons,
        Map<String, Object> policy,
        Map<String, Integer> counts,
        LayerScore conformance,
        LayerScore reliability
) {

    public record LayerScore(int passed, int total) {
    }
}
