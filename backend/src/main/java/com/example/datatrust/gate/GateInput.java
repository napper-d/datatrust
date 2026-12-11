package com.example.datatrust.gate;

import java.util.List;
import java.util.Set;

/**
 * Gate 的输入。刻意与数据库解耦，方便对判定逻辑做纯单元测试。
 *
 * @param expectedUnits        本次运行应产生的证据条数（一个用例 × 一个引擎 = 一条）
 * @param acceptedCaseEngines  已被 {@code ACCEPTED} 豁免的 {@code caseId|engine}
 */
public record GateInput(
        long runId,
        String contractVersion,
        int expectedUnits,
        List<CaseResult> results,
        List<AssertionView> assertions,
        Set<String> acceptedCaseEngines
) {

    /**
     * 一条用例在一个引擎上的结果。
     *
     * @param status         PASS / FAIL / ERROR / SKIPPED / PENDING / RUNNING
     * @param evidenceSource LIVE / RECORDED / SYNTHETIC
     */
    public record CaseResult(
            Long resultId,
            String caseId,
            String engine,
            String status,
            String severity,
            String evidenceSource
    ) {
    }

    /** 一条断言结果。断言层只关心是否 FAIL、以及严重级别。 */
    public record AssertionView(
            String ruleId,
            String ruleType,
            String target,
            String severity,
            String status
    ) {
    }
}
