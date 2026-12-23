package com.example.datatrust.web;

import com.example.datatrust.suite.RunService;
import com.example.datatrust.suite.TestRun;
import com.example.datatrust.web.dto.AssertionResultView;
import com.example.datatrust.web.dto.CaseDiff;
import com.example.datatrust.web.dto.CreateRunRequest;
import com.example.datatrust.web.dto.ErrorResponse;
import com.example.datatrust.web.dto.RunDetail;
import com.example.datatrust.web.dto.RunResultView;
import com.example.datatrust.web.dto.RunSummary;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 运行触发与查询。触发立即返回 202，执行由 {@code RunOrchestrator} 异步完成。
 */
@Tag(name = "runs", description = "触发、查询与取消异步测试运行")
@RestController
@RequestMapping("/api/runs")
public class RunController {

    private static final String RUN_SUMMARY_EXAMPLE =
            "{\"id\":12,\"suiteId\":1,\"suiteName\":\"movie-dw\",\"status\":\"SUCCESS\",\"trigger\":\"MANUAL\","
                    + "\"contractVersion\":\"20261202\",\"sutBuild\":\"local\",\"sutCommit\":\"2a11fd6\","
                    + "\"totalCases\":17,\"completedCases\":17,\"gate\":\"PASS\",\"passed\":33,\"failed\":0,"
                    + "\"error\":0,\"passedCases\":17,\"failedCases\":0,\"errorCases\":0,"
                    + "\"engines\":[\"postgres\",\"hive\",\"neo4j\"],\"createdAt\":\"2026-12-23T08:00:00Z\","
                    + "\"startedAt\":\"2026-12-23T08:00:01Z\",\"finishedAt\":\"2026-12-23T08:00:20Z\"}";

    private static final String RUN_SUMMARY_LIST_EXAMPLE = "[" + RUN_SUMMARY_EXAMPLE + "]";

    private static final String RUN_DETAIL_EXAMPLE = "{\"run\":" + RUN_SUMMARY_EXAMPLE
            + ",\"progress\":{\"state\":\"SUCCESS\",\"completed\":17,\"total\":17,"
            + "\"updatedAt\":\"2026-12-23T08:00:20Z\"},"
            + "\"counts\":{\"PASS\":33,\"FAIL\":0,\"ERROR\":0,\"SKIPPED\":0,\"PENDING\":0,\"RUNNING\":0}}";

    private static final String RUN_RESULTS_EXAMPLE =
            "[{\"id\":101,\"caseId\":\"B01\",\"engine\":\"hive\",\"status\":\"PASS\",\"layer\":\"CONFORMANCE\","
                    + "\"rowCount\":120,\"elapsedMs\":831,\"goldenVersion\":\"20261202\","
                    + "\"evidenceSource\":\"RECORDED\",\"truncated\":false,\"errorMessage\":null}]";

    private static final String CASE_DIFF_EXAMPLE =
            "[{\"caseId\":\"B01\",\"title\":\"每年实体数量\",\"diff\":{\"summary\":{\"matched\":119,"
                    + "\"missing\":0,\"extra\":0,\"mismatch\":1,\"total\":120},\"rows\":[{\"key\":[2000],"
                    + "\"golden\":[120],\"postgres\":[121],\"hive\":[120],\"status\":\"MISMATCH\"}]}}]";

    private static final String ASSERTIONS_EXAMPLE =
            "[{\"id\":701,\"ruleId\":\"PK_product_asin\",\"ruleType\":\"UNIQUENESS\",\"target\":\"product\","
                    + "\"severity\":\"CRITICAL\",\"status\":\"PASS\",\"actualValue\":{},"
                    + "\"evidence\":{\"scope\":\"sample\"},\"createdAt\":\"2026-12-23T08:00:15Z\"}]";

    private static final String ERR_INVALID_REQUEST =
            "{\"code\":\"INVALID_REQUEST\",\"message\":\"trigger 只能是 MANUAL / CI / CONTRACT_CHANGE，收到：BAD\","
                    + "\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_RUN_NOT_FOUND =
            "{\"code\":\"NOT_FOUND\",\"message\":\"运行不存在：999999\",\"details\":{\"runId\":999999},"
                    + "\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_SUITE_NOT_FOUND =
            "{\"code\":\"NOT_FOUND\",\"message\":\"套件不存在：999999\",\"details\":{\"suiteId\":999999},"
                    + "\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_CONTRACT_VIOLATION =
            "{\"code\":\"CONTRACT_VIOLATION\",\"message\":\"套件没有任何用例，请先重新导入 suite.yaml\","
                    + "\"details\":{\"suiteId\":1},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_INTERNAL =
            "{\"code\":\"INTERNAL\",\"message\":\"服务内部错误\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private final RunService runs;

    public RunController(RunService runs) {
        this.runs = runs;
    }

    @Operation(
            summary = "触发一次运行（202 + Location）",
            description = "创建一条 PENDING 运行并投递到 JMS 队列后立即返回 202，不等待用例执行完成；"
                    + "Location 响应头指向 GET /api/runs/{id}。请求体可省略或传 {}：suiteId 缺省取最近导入的套件，"
                    + "trigger 缺省为 MANUAL（允许 MANUAL / CI / CONTRACT_CHANGE），contractVersion 缺省取套件版本。"
                    + "实际执行结果与进度请再查询运行详情。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "202",
                description = "已受理；返回当前运行摘要（PENDING），Location: /api/runs/{id}",
                content = @Content(
                        schema = @Schema(implementation = RunSummary.class),
                        examples = @ExampleObject(name = "已受理", value = RUN_SUMMARY_EXAMPLE))),
        @ApiResponse(
                responseCode = "400",
                description = "请求体不是合法 JSON，或 trigger 不在允许值内（INVALID_REQUEST）",
                content = @Content(
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "非法 trigger", value = ERR_INVALID_REQUEST))),
        @ApiResponse(
                responseCode = "404",
                description = "指定的 suiteId 不存在，或尚未导入任何套件（NOT_FOUND）",
                content = @Content(
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "套件不存在", value = ERR_SUITE_NOT_FOUND))),
        @ApiResponse(
                responseCode = "422",
                description = "套件没有任何查询用例（CONTRACT_VIOLATION）",
                content = @Content(
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "空套件", value = ERR_CONTRACT_VIOLATION))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @PostMapping
    public ResponseEntity<RunSummary> create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = false,
                    description = "所有字段可选；省略或 {} 时使用最近导入的套件、trigger=MANUAL、套件版本",
                    content = @Content(
                            schema = @Schema(implementation = CreateRunRequest.class),
                            examples = @ExampleObject(
                                    name = "手动触发",
                                    value = "{\"suiteId\":1,\"trigger\":\"MANUAL\",\"contractVersion\":\"20261202\"}")))
            @RequestBody(required = false) CreateRunRequest request) {
        TestRun run = runs.create(request);
        runs.submit(run.getId());
        return ResponseEntity.accepted()
                .location(URI.create("/api/runs/" + run.getId()))
                .body(runs.summary(run.getId()));
    }

    @Operation(
            summary = "最近的运行",
            description = "按创建时间倒序返回运行摘要。limit 默认 20；小于 1 按 1、大于 100 按 100 处理，"
                    + "但底层只取最近 20 条，因此实际最多返回 20 条。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "运行摘要列表（可能为空数组）",
                content = @Content(
                        array = @ArraySchema(schema = @Schema(implementation = RunSummary.class)),
                        examples = @ExampleObject(name = "最近运行", value = RUN_SUMMARY_LIST_EXAMPLE))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping
    public List<RunSummary> list(
            @Parameter(description = "返回条数上限，默认 20；小于 1 按 1、大于 100 按 100 处理（当前实际最多返回 20 条）",
                    example = "20")
            @RequestParam(defaultValue = "20") int limit) {
        return runs.recent(limit);
    }

    @Operation(
            summary = "运行详情：摘要 + 进度 + 结果计数",
            description = "返回 run（摘要）、progress（状态与已完成/总用例数）和 counts（各结果状态条数）。"
                    + "运行不存在返回 404 NOT_FOUND。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "运行详情",
                content = @Content(
                        schema = @Schema(implementation = RunDetail.class),
                        examples = @ExampleObject(name = "运行详情", value = RUN_DETAIL_EXAMPLE))),
        @ApiResponse(
                responseCode = "404",
                description = "运行不存在（NOT_FOUND）",
                content = @Content(
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "运行不存在", value = ERR_RUN_NOT_FOUND))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping("/{id}")
    public RunDetail detail(
            @Parameter(description = "运行 ID", example = "12") @PathVariable long id) {
        return runs.detail(id);
    }

    @Operation(
            summary = "运行的全部结果",
            description = "返回该运行每个（用例 × 引擎实现）一条结果：status、layer、evidenceSource、"
                    + "rowCount、elapsedMs、truncated、errorMessage 等。运行不存在返回 404 NOT_FOUND。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "结果列表（可能为空数组）",
                content = @Content(
                        array = @ArraySchema(schema = @Schema(implementation = RunResultView.class)),
                        examples = @ExampleObject(name = "Hive 结果", value = RUN_RESULTS_EXAMPLE))),
        @ApiResponse(
                responseCode = "404",
                description = "运行不存在（NOT_FOUND）",
                content = @Content(
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "运行不存在", value = ERR_RUN_NOT_FOUND))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping("/{id}/results")
    public List<RunResultView> results(
            @Parameter(description = "运行 ID", example = "12") @PathVariable long id) {
        return runs.results(id);
    }

    @Operation(
            summary = "运行的跨引擎差异视图（按用例聚合）",
            description = "按用例返回 diff（{summary, rows[]}），把 Golden 与各引擎结果并排展示，"
                    + "只列不一致或缺失的行（最多 10 行）。运行不存在返回 404 NOT_FOUND。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "跨引擎差异列表（可能为空数组）",
                content = @Content(
                        array = @ArraySchema(schema = @Schema(implementation = CaseDiff.class)),
                        examples = @ExampleObject(name = "B01 差异", value = CASE_DIFF_EXAMPLE))),
        @ApiResponse(
                responseCode = "404",
                description = "运行不存在（NOT_FOUND）",
                content = @Content(
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "运行不存在", value = ERR_RUN_NOT_FOUND))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping("/{id}/diff")
    public List<CaseDiff> diff(
            @Parameter(description = "运行 ID", example = "12") @PathVariable long id) {
        return runs.diffs(id);
    }

    @Operation(
            summary = "运行的数据可靠性断言结果",
            description = "返回该运行写入的数据质量断言执行结果（ruleId、ruleType、target、severity、status、"
                    + "actualValue、evidence；抽样库证据带 scope=sample）。运行不存在返回 404 NOT_FOUND。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "断言结果列表（可能为空数组）",
                content = @Content(
                        array = @ArraySchema(schema = @Schema(implementation = AssertionResultView.class)),
                        examples = @ExampleObject(name = "断言结果", value = ASSERTIONS_EXAMPLE))),
        @ApiResponse(
                responseCode = "404",
                description = "运行不存在（NOT_FOUND）",
                content = @Content(
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "运行不存在", value = ERR_RUN_NOT_FOUND))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping("/{id}/assertions")
    public List<AssertionResultView> assertions(
            @Parameter(description = "运行 ID", example = "12") @PathVariable long id) {
        return runs.assertions(id);
    }

    @Operation(
            summary = "取消运行",
            description = "请求取消运行并立即返回当前 RunSummary。取消是协作式的：PENDING/RUNNING 会转为 "
                    + "CANCELLED，但已开始的阻塞查询不保证立即停止；已结束（SUCCESS/FAILED/CANCELLED）的运行"
                    + "再次取消是幂等的 no-op。运行不存在返回 404 NOT_FOUND。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "取消请求后的运行摘要（可能已是终态 CANCELLED 或原本的 SUCCESS/FAILED）",
                content = @Content(
                        schema = @Schema(implementation = RunSummary.class),
                        examples = @ExampleObject(name = "当前运行摘要", value = RUN_SUMMARY_EXAMPLE))),
        @ApiResponse(
                responseCode = "404",
                description = "运行不存在（NOT_FOUND）",
                content = @Content(
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "运行不存在", value = ERR_RUN_NOT_FOUND))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @PostMapping("/{id}/cancel")
    public RunSummary cancel(
            @Parameter(description = "要取消的运行 ID", example = "12") @PathVariable long id) {
        runs.cancel(id);
        return runs.summary(id);
    }
}
