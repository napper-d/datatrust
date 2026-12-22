package com.example.datatrust.report;

import com.example.datatrust.web.dto.GateView;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 一次运行报告的只读聚合模型。JSON 与 Markdown 渲染器共用，字段只增不改。
 *
 * <p>粒度固定为单次运行（{@code runId}），不跨运行汇总；所有内容都来自该次运行的
 * {@code test_result}、{@code assertion_result}、{@code gate_result} 与关联的 {@code issue}。
 */
public record ReportModel(
        String schemaVersion,
        Instant generatedAt,
        RunInfo run,
        GateView gate,
        Summary summary,
        List<ConformanceRow> conformance,
        List<ReliabilityRow> reliability,
        List<IssueRow> issues,
        List<String> notes
) {

    public record RunInfo(
            Long id,
            Long suiteId,
            String suiteName,
            String status,
            String trigger,
            String contractVersion,
            String sutBuild,
            String sutCommit,
            int totalCases,
            int completedCases,
            int passedCases,
            int failedCases,
            int errorCases,
            int passedImplementations,
            int failedImplementations,
            int errorImplementations,
            List<String> engines,
            Instant createdAt,
            Instant startedAt,
            Instant finishedAt
    ) {
    }

    public record Summary(
            int conformancePassed,
            int conformanceTotal,
            int reliabilityPassed,
            int reliabilityTotal,
            Map<String, Integer> evidenceSources,
            int issuesTotal,
            int blockers,
            int warnings
    ) {
    }

    public record ConformanceRow(
            Long resultId,
            String caseId,
            String title,
            String engine,
            String status,
            String layer,
            String evidenceSource,
            Integer rowCount,
            Long elapsedMs,
            String goldenVersion,
            boolean truncated,
            String errorMessage
    ) {
    }

    public record ReliabilityRow(
            Long id,
            String ruleId,
            String ruleType,
            String target,
            String severity,
            String status,
            String observed,
            String threshold,
            Integer sampleSize,
            String scope,
            String message,
            JsonNode actualValue,
            JsonNode evidence
    ) {
    }

    public record IssueRow(
            Long id,
            String caseId,
            String engine,
            String severity,
            String status,
            String title,
            String source,
            Long firstSeenRun,
            Long lastSeenRun,
            Instant createdAt,
            Instant updatedAt
    ) {
    }
}
