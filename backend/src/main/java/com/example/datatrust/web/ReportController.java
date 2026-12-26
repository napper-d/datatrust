package com.example.datatrust.web;

import com.example.datatrust.report.ReportExport;
import com.example.datatrust.report.ReportService;
import com.example.datatrust.web.dto.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 单次运行报告导出。{@code format} 支持 {@code json}（默认）与 {@code md}。
 */
@Tag(name = "reports", description = "单次运行验收报告导出（JSON / Markdown，粒度固定为一次运行）")
@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private static final String JSON_REPORT_EXAMPLE =
            "{\"schemaVersion\":\"1.0\",\"generatedAt\":\"2026-12-24T02:30:00Z\","
                    + "\"run\":{\"id\":15,\"suiteId\":1,\"suiteName\":\"movie-dw\",\"status\":\"SUCCESS\","
                    + "\"trigger\":\"MANUAL\",\"contractVersion\":\"20261202\",\"sutBuild\":\"local\","
                    + "\"sutCommit\":\"2688ebd\",\"totalCases\":17,\"completedCases\":17,\"passedCases\":17,"
                    + "\"failedCases\":0,\"errorCases\":0,\"passedImplementations\":33,"
                    + "\"failedImplementations\":0,\"errorImplementations\":0,"
                    + "\"engines\":[\"postgres\",\"hive\",\"neo4j\"],\"createdAt\":\"2026-12-23T09:00:00Z\","
                    + "\"startedAt\":\"2026-12-23T09:00:01Z\",\"finishedAt\":\"2026-12-23T09:00:20Z\"},"
                    + "\"gate\":{\"runId\":15,\"decision\":\"PASS\",\"score\":100,\"label\":\"通过\","
                    + "\"decidedAt\":\"2026-12-23T09:00:20Z\",\"reasons\":[],"
                    + "\"policy\":{\"source\":\"packs/movie-dw/gate.yaml\",\"requireAllPass\":true,"
                    + "\"blockOnCaseFailure\":true,\"blockOnCriticalAssertion\":true,"
                    + "\"blockOnCoreQueryFailure\":true,\"warnOnAcceptedOnly\":true,\"warnOnFixtureOnly\":true,"
                    + "\"warnPerformanceRegression\":0.2,\"ignoreSeverity\":[\"LOW\"],"
                    + "\"exitCodes\":{\"PASS\":0,\"WARN\":0,\"BLOCK\":1}},"
                    + "\"counts\":{\"BLOCKER\":0,\"WARNING\":0},\"conformance\":{\"passed\":33,\"total\":33},"
                    + "\"reliability\":{\"passed\":24,\"total\":24}},"
                    + "\"summary\":{\"conformancePassed\":33,\"conformanceTotal\":33,"
                    + "\"reliabilityPassed\":24,\"reliabilityTotal\":24,"
                    + "\"evidenceSources\":{\"LIVE\":33,\"RECORDED\":0,\"SYNTHETIC\":0},"
                    + "\"issuesTotal\":0,\"blockers\":0,\"warnings\":0},"
                    + "\"conformance\":[{\"resultId\":101,\"caseId\":\"B01\",\"title\":\"年度电影数\","
                    + "\"engine\":\"hive\",\"status\":\"PASS\",\"layer\":\"CONFORMANCE\","
                    + "\"evidenceSource\":\"LIVE\",\"rowCount\":120,\"elapsedMs\":831,"
                    + "\"goldenVersion\":\"20261202-sample\",\"truncated\":false}],"
                    + "\"reliability\":[{\"id\":701,\"ruleId\":\"PK_product_asin\",\"ruleType\":\"UNIQUENESS\","
                    + "\"target\":\"product\",\"severity\":\"CRITICAL\",\"status\":\"PASS\",\"observed\":\"0\","
                    + "\"threshold\":\"0\",\"sampleSize\":10228,\"scope\":\"sample\"}],"
                    + "\"issues\":[],\"notes\":[\"粒度：一次运行（run #15）；不跨运行汇总。\"]}";

    private static final String MD_REPORT_EXAMPLE =
            "# DataTrust 验收报告 · 运行 #15\n\n"
                    + "| 项目 | 值 |\n|---|---|\n"
                    + "| 套件 / 契约版本 | movie-dw @ 20261202 |\n"
                    + "| 触发方式 | MANUAL（构建 local · 提交 2688ebd） |\n"
                    + "| 运行状态 | SUCCESS（17/17 用例完成） |\n"
                    + "| Gate 结论 | **PASS**（通过 · 评分 100） |\n\n"
                    + "## 1. 结论摘要\n\n"
                    + "| 维度 | 通过 / 总数 | 说明 |\n|---|---|---|\n"
                    + "| 一致性（CONFORMANCE） | 33 / 33 | 每个查询实现 vs golden（共 33 个实现项） |\n"
                    + "| 可靠性（RELIABILITY） | 24 / 24 | 抽样库 smoke，`scope: sample`，不参与 100% 契约口径 |\n\n"
                    + "## 2. 一致性结果（33 个实现）\n\n...\n";

    private static final String ERR_INVALID_FORMAT =
            "{\"code\":\"INVALID_REQUEST\",\"message\":\"format 只能是 json / md，收到：pdf\","
                    + "\"details\":{\"format\":\"pdf\",\"allowed\":[\"json\",\"md\"]},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_RUN_NOT_FOUND =
            "{\"code\":\"NOT_FOUND\",\"message\":\"运行不存在：999\",\"details\":{\"runId\":999},"
                    + "\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_INTERNAL =
            "{\"code\":\"INTERNAL\",\"message\":\"服务内部错误\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    @Operation(summary = "导出单次运行报告（format=json|md，默认 json）",
            description = "按当前数据聚合一次运行的 test_result、assertion_result、gate_result 与关联 issue，"
                    + "渲染为 JSON 或 Markdown 验收报告并覆盖保存到 report 表（同一 runId + format 只保留一行快照），"
                    + "响应带 Content-Disposition: attachment; filename=\"datatrust-run-<runId>.<format>\"。"
                    + "JSON 顶层字段：schemaVersion、generatedAt、run、gate（未评估时省略）、summary、conformance、"
                    + "reliability、issues、notes；Markdown 固定五节。只导出一次运行，不跨运行汇总。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "报告正文：format=json 返回 application/json;charset=UTF-8，format=md 返回 text/markdown;charset=UTF-8",
                content = {
                    @Content(
                            mediaType = "application/json;charset=UTF-8",
                            schema = @Schema(type = "string"),
                            examples = @ExampleObject(name = "format=json", value = JSON_REPORT_EXAMPLE)),
                    @Content(
                            mediaType = "text/markdown;charset=UTF-8",
                            schema = @Schema(type = "string"),
                            examples = @ExampleObject(name = "format=md", value = MD_REPORT_EXAMPLE))
                }),
        @ApiResponse(
                responseCode = "400",
                description = "format 不是 json / md（INVALID_REQUEST，details.allowed=[\"json\",\"md\"]），或 runId 不是整数",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "非法 format", value = ERR_INVALID_FORMAT))),
        @ApiResponse(
                responseCode = "404",
                description = "运行不存在（NOT_FOUND），details.runId 为请求的 ID",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "运行不存在", value = ERR_RUN_NOT_FOUND))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping("/{runId}")
    public ResponseEntity<String> export(
            @Parameter(description = "运行 ID（POST /api/runs 返回的 id）", example = "15")
            @PathVariable long runId,
            @Parameter(description = "报告格式：json（默认，省略或空白按 json）或 md；大小写不敏感，其他值返回 400",
                    example = "md")
            @RequestParam(required = false) String format) {
        ReportExport report = reports.export(runId, format);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(report.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + report.filename() + "\"")
                .body(report.content());
    }
}
