package com.example.datatrust.report;

import com.example.datatrust.gate.GateService;
import com.example.datatrust.issue.IssueService;
import com.example.datatrust.suite.QueryCase;
import com.example.datatrust.suite.QueryCaseRepository;
import com.example.datatrust.suite.RunService;
import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;
import com.example.datatrust.web.dto.AssertionResultView;
import com.example.datatrust.web.dto.GateView;
import com.example.datatrust.web.dto.IssueView;
import com.example.datatrust.web.dto.RunResultView;
import com.example.datatrust.web.dto.RunSummary;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 报告导出：按单次运行聚合证据，交给 {@link ReportRenderer} 渲染，并按
 * {@code (run_id, format)} 覆盖保存到 {@code report} 表。
 *
 * <p>每次导出都按当前数据重新渲染；同一个运行 + 格式只保留一行快照。
 */
@Service
public class ReportService {

    public static final String SCHEMA_VERSION = "1.0";
    public static final String FORMAT_JSON = "json";
    public static final String FORMAT_MD = "md";
    private static final String JSON_CONTENT_TYPE = "application/json;charset=UTF-8";
    private static final String MARKDOWN_CONTENT_TYPE = "text/markdown;charset=UTF-8";

    private final RunService runs;
    private final QueryCaseRepository cases;
    private final IssueService issues;
    private final GateService gates;
    private final ReportRepository reports;
    private final Map<String, ReportRenderer> renderers;

    public ReportService(
            RunService runs,
            QueryCaseRepository cases,
            IssueService issues,
            GateService gates,
            ReportRepository reports,
            List<ReportRenderer> renderers) {
        this.runs = runs;
        this.cases = cases;
        this.issues = issues;
        this.gates = gates;
        this.reports = reports;
        this.renderers = renderers.stream()
                .collect(Collectors.toUnmodifiableMap(ReportRenderer::format, Function.identity()));
    }

    @Transactional
    public ReportExport export(long runId, String rawFormat) {
        String format = normalizeFormat(rawFormat);
        ReportRenderer renderer = renderers.get(format);
        ReportModel model = assemble(runId);
        String content = renderer.render(model);

        Report row = reports.findByRunIdAndFormat(runId, format).orElseGet(Report::new);
        row.setRunId(runId);
        row.setFormat(format);
        row.setContent(content);
        row.setCreatedAt(model.generatedAt());
        reports.save(row);

        return new ReportExport(
                format,
                FORMAT_MD.equals(format) ? MARKDOWN_CONTENT_TYPE : JSON_CONTENT_TYPE,
                "datatrust-run-" + runId + "." + format,
                content,
                model.generatedAt());
    }

    private String normalizeFormat(String rawFormat) {
        String format = rawFormat == null || rawFormat.isBlank()
                ? FORMAT_JSON
                : rawFormat.trim().toLowerCase(Locale.ROOT);
        if (!renderers.containsKey(format)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST,
                    "format 只能是 json / md，收到：" + rawFormat,
                    Map.of("format", rawFormat == null ? "" : rawFormat,
                            "allowed", List.of(FORMAT_JSON, FORMAT_MD)));
        }
        return format;
    }

    private ReportModel assemble(long runId) {
        RunSummary run = runs.summary(runId);
        List<RunResultView> results = runs.results(runId);
        List<AssertionResultView> assertionViews = runs.assertions(runId);
        GateView gate = gates.latest(runId).orElse(null);
        Long boxedRunId = runId;

        Map<String, QueryCase> caseByQueryId = cases.findBySuiteIdOrderByQueryIdAsc(run.suiteId()).stream()
                .collect(Collectors.toMap(QueryCase::getQueryId, Function.identity(), (a, b) -> a));

        List<ReportModel.ConformanceRow> conformance = results.stream()
                .sorted(Comparator.comparing(RunResultView::caseId).thenComparing(RunResultView::engine))
                .map(row -> {
                    QueryCase queryCase = caseByQueryId.get(row.caseId());
                    return new ReportModel.ConformanceRow(
                            row.id(),
                            row.caseId(),
                            queryCase == null ? null : queryCase.getTitle(),
                            row.engine(),
                            row.status(),
                            row.layer(),
                            row.evidenceSource(),
                            row.rowCount(),
                            row.elapsedMs(),
                            row.goldenVersion(),
                            row.truncated(),
                            row.errorMessage());
                })
                .toList();

        List<ReportModel.ReliabilityRow> reliability = assertionViews.stream()
                .map(this::toReliabilityRow)
                .toList();

        List<ReportModel.IssueRow> runIssues = issues.list(null, null, null).stream()
                .filter(issue -> boxedRunId.equals(issue.firstSeenRun()) || boxedRunId.equals(issue.lastSeenRun()))
                .map(this::toIssueRow)
                .toList();

        int conformancePassed = 0;
        int conformanceTotal = 0;
        int reliabilityPassed = 0;
        int reliabilityTotal = 0;
        Map<String, Integer> evidenceSources = new LinkedHashMap<>();
        evidenceSources.put("LIVE", 0);
        evidenceSources.put("RECORDED", 0);
        evidenceSources.put("SYNTHETIC", 0);
        for (RunResultView row : results) {
            if ("RELIABILITY".equals(row.layer())) {
                reliabilityTotal++;
                if ("PASS".equals(row.status())) {
                    reliabilityPassed++;
                }
            } else {
                conformanceTotal++;
                if ("PASS".equals(row.status())) {
                    conformancePassed++;
                }
            }
            String source = row.evidenceSource() == null || row.evidenceSource().isBlank()
                    ? "UNKNOWN"
                    : row.evidenceSource();
            evidenceSources.merge(source, 1, Integer::sum);
        }
        for (AssertionResultView assertion : assertionViews) {
            reliabilityTotal++;
            if ("PASS".equals(assertion.status())) {
                reliabilityPassed++;
            }
        }

        int blockers = 0;
        int warnings = 0;
        if (gate != null && gate.counts() != null) {
            blockers = gate.counts().getOrDefault("BLOCKER", 0);
            warnings = gate.counts().getOrDefault("WARNING", 0);
        }

        Instant generatedAt = Instant.now();
        ReportModel.RunInfo runInfo = new ReportModel.RunInfo(
                run.id(),
                run.suiteId(),
                run.suiteName(),
                run.status(),
                run.trigger(),
                run.contractVersion(),
                run.sutBuild(),
                run.sutCommit(),
                run.totalCases(),
                run.completedCases(),
                run.passedCases(),
                run.failedCases(),
                run.errorCases(),
                run.passed(),
                run.failed(),
                run.error(),
                run.engines(),
                run.createdAt(),
                run.startedAt(),
                run.finishedAt());
        ReportModel.Summary summary = new ReportModel.Summary(
                conformancePassed,
                conformanceTotal,
                reliabilityPassed,
                reliabilityTotal,
                evidenceSources,
                runIssues.size(),
                blockers,
                warnings);
        List<String> notes = buildNotes(runId, reliability);
        return new ReportModel(
                SCHEMA_VERSION,
                generatedAt,
                runInfo,
                gate,
                summary,
                conformance,
                reliability,
                runIssues,
                notes);
    }

    private ReportModel.ReliabilityRow toReliabilityRow(AssertionResultView assertion) {
        JsonNode actual = assertion.actualValue();
        JsonNode evidence = assertion.evidence();
        return new ReportModel.ReliabilityRow(
                assertion.id(),
                assertion.ruleId(),
                assertion.ruleType(),
                assertion.target(),
                assertion.severity(),
                assertion.status(),
                observed(actual, evidence),
                text(evidence, "threshold"),
                integer(evidence, "sampleSize"),
                text(evidence, "scope"),
                text(evidence, "message"),
                actual,
                evidence);
    }

    private ReportModel.IssueRow toIssueRow(IssueView issue) {
        String source = "manual".equalsIgnoreCase(text(issue.detail(), "source")) ? "manual" : "auto";
        return new ReportModel.IssueRow(
                issue.id(),
                issue.caseId(),
                issue.engine(),
                issue.severity(),
                issue.status(),
                issue.title(),
                source,
                issue.firstSeenRun(),
                issue.lastSeenRun(),
                issue.createdAt(),
                issue.updatedAt());
    }

    private static String observed(JsonNode actual, JsonNode evidence) {
        if (actual != null && actual.hasNonNull("value")) {
            return actual.get("value").asText();
        }
        if (evidence != null && evidence.hasNonNull("observed")) {
            return evidence.get("observed").asText();
        }
        return null;
    }

    private static String text(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) {
            return null;
        }
        String value = node.get(field).asText();
        return value.isBlank() ? null : value;
    }

    private static Integer integer(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) {
            return null;
        }
        JsonNode value = node.get(field);
        return value.isNumber() ? value.asInt() : null;
    }

    private static List<String> buildNotes(long runId, List<ReportModel.ReliabilityRow> reliability) {
        List<String> notes = new ArrayList<>();
        notes.add("粒度：一次运行（run #" + runId + "）；不跨运行汇总。");
        notes.add("数据来源：本次运行的 test_result、assertion_result、gate_result 与 issue 记录。");
        boolean allSample = !reliability.isEmpty()
                && reliability.stream().allMatch(row -> "sample".equals(row.scope()));
        if (allSample) {
            notes.add("可靠性断言在抽样库上执行（scope = sample），不参与 100% 契约验收口径。");
        } else if (reliability.isEmpty()) {
            notes.add("本次运行没有可靠性断言结果。");
        } else {
            notes.add("可靠性断言的样本范围见各条 scope 字段。");
        }
        notes.add("证据来源如实记录（LIVE / RECORDED / SYNTHETIC），不把 RECORDED 写成 LIVE；SYNTHETIC 不得进入验收运行。");
        notes.add("Gate 结论以 gate.decision 为准；score 与 label 仅用于展示。");
        notes.add("不含：证据包 ZIP、原始差异明细导出、性能观测（observation）。");
        return List.copyOf(notes);
    }
}
