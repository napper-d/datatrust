package com.example.datatrust.web;

import com.example.datatrust.gate.AcceptanceService;
import com.example.datatrust.gate.GateService;
import com.example.datatrust.web.dto.ErrorResponse;
import com.example.datatrust.web.dto.EvaluateGateRequest;
import com.example.datatrust.web.dto.GateView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 验收 Gate。{@code POST /evaluate} 会同时同步问题台账，是 M3 运行收尾的入口。
 */
@Tag(name = "gates", description = "验收 Gate：评估（同时同步问题台账）与读取最近一次结论")
@RestController
@RequestMapping("/api/gates")
public class GateController {

    private static final String GATE_PASS_EXAMPLE =
            "{\"runId\":15,\"decision\":\"PASS\",\"score\":100,\"label\":\"通过\","
                    + "\"decidedAt\":\"2026-12-23T09:00:20Z\",\"reasons\":[],"
                    + "\"policy\":{\"source\":\"packs/movie-dw/gate.yaml\",\"requireAllPass\":true,"
                    + "\"blockOnCaseFailure\":true,\"blockOnCriticalAssertion\":true,"
                    + "\"blockOnCoreQueryFailure\":true,\"warnOnAcceptedOnly\":true,\"warnOnFixtureOnly\":true,"
                    + "\"warnPerformanceRegression\":0.2,\"ignoreSeverity\":[\"LOW\"],"
                    + "\"exitCodes\":{\"PASS\":0,\"WARN\":0,\"BLOCK\":1}},"
                    + "\"counts\":{\"BLOCKER\":0,\"WARNING\":0},"
                    + "\"conformance\":{\"passed\":33,\"total\":33},"
                    + "\"reliability\":{\"passed\":24,\"total\":24}}";

    private static final String GATE_BLOCK_EXAMPLE =
            "{\"runId\":12,\"decision\":\"BLOCK\",\"score\":98,\"label\":\"阻断\","
                    + "\"decidedAt\":\"2026-12-23T08:30:00Z\","
                    + "\"reasons\":[{\"code\":\"CASE_FAILED\",\"severity\":\"BLOCKER\","
                    + "\"message\":\"B01 on hive 结果与 golden 不一致\","
                    + "\"details\":{\"caseId\":\"B01\",\"engine\":\"hive\",\"resultId\":101}}],"
                    + "\"policy\":{\"source\":\"packs/movie-dw/gate.yaml\",\"requireAllPass\":true,"
                    + "\"blockOnCaseFailure\":true,\"blockOnCriticalAssertion\":true,"
                    + "\"blockOnCoreQueryFailure\":true,\"warnOnAcceptedOnly\":true,\"warnOnFixtureOnly\":true,"
                    + "\"warnPerformanceRegression\":0.2,\"ignoreSeverity\":[\"LOW\"],"
                    + "\"exitCodes\":{\"PASS\":0,\"WARN\":0,\"BLOCK\":1}},"
                    + "\"counts\":{\"BLOCKER\":1,\"WARNING\":0},"
                    + "\"conformance\":{\"passed\":32,\"total\":33},"
                    + "\"reliability\":{\"passed\":24,\"total\":24}}";

    private static final String ERR_INVALID_REQUEST =
            "{\"code\":\"INVALID_REQUEST\",\"message\":\"缺少 runId 字段\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_RUN_NOT_FOUND =
            "{\"code\":\"NOT_FOUND\",\"message\":\"运行不存在：999\",\"details\":{\"runId\":999},"
                    + "\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_GATE_NOT_FOUND =
            "{\"code\":\"NOT_FOUND\",\"message\":\"运行 15 还没有 Gate 结论，请先调用 POST /api/gates/evaluate\","
                    + "\"details\":{\"runId\":15},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_TYPE_MISMATCH =
            "{\"code\":\"INVALID_REQUEST\",\"message\":\"参数类型错误：runId\",\"details\":{\"parameter\":\"runId\"},"
                    + "\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_INTERNAL =
            "{\"code\":\"INTERNAL\",\"message\":\"服务内部错误\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private final AcceptanceService acceptance;
    private final GateService gates;

    public GateController(AcceptanceService acceptance, GateService gates) {
        this.acceptance = acceptance;
        this.gates = gates;
    }

    @Operation(summary = "评估一次运行的 Gate（同时同步问题台账）",
            description = "对一次运行执行验收收尾，顺序固定：按 rules.yaml 跑数据可靠性断言 → 同步问题台账"
                    + "（失败结果自动建单、回归通过自动关闭）→ 判定 Gate 并落库。一次运行只保留最近一行结论，"
                    + "重复评估会覆盖并刷新 decidedAt。判定以 decision 为准：全部通过才是 PASS；只有 ACCEPTED 豁免或"
                    + "证据来自 RECORDED 时为 WARN；任一未豁免失败、CRITICAL 断言失败、实现未执行或出现 SYNTHETIC 证据时为 BLOCK。"
                    + "score 与 label 仅用于展示。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "本次运行的 Gate 结论（PASS / WARN / BLOCK）及判定理由",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = GateView.class),
                        examples = {
                            @ExampleObject(name = "全部通过", value = GATE_PASS_EXAMPLE),
                            @ExampleObject(name = "存在未豁免失败", value = GATE_BLOCK_EXAMPLE)
                        })),
        @ApiResponse(
                responseCode = "400",
                description = "缺少 runId 字段、请求体不是合法 JSON，或 runId 不是数字（INVALID_REQUEST）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "缺少 runId", value = ERR_INVALID_REQUEST))),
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
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true,
            description = "要评估的运行 ID；请求体省略或缺少 runId 返回 400",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = EvaluateGateRequest.class),
                    examples = @ExampleObject(name = "评估运行 15", value = "{\"runId\":15}")))
    @PostMapping("/evaluate")
    public GateView evaluate(@RequestBody(required = false) EvaluateGateRequest request) {
        if (request == null || request.runId() == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "缺少 runId 字段");
        }
        return acceptance.onRunFinished(request.runId());
    }

    @Operation(summary = "读取一次运行最近一次的 Gate 结论",
            description = "只读读取一次运行最近一次落库的 Gate 结论，不重新评估、不跑断言、不同步问题台账。"
                    + "运行不存在，或该运行还没有评估过 Gate，都返回 404 NOT_FOUND。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "最近一次 Gate 结论",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = GateView.class),
                        examples = @ExampleObject(name = "全部通过", value = GATE_PASS_EXAMPLE))),
        @ApiResponse(
                responseCode = "400",
                description = "runId 不是整数（INVALID_REQUEST）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "参数类型错误", value = ERR_TYPE_MISMATCH))),
        @ApiResponse(
                responseCode = "404",
                description = "运行不存在，或该运行还没有 Gate 结论（NOT_FOUND），details.runId 为请求的 ID",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = {
                            @ExampleObject(name = "尚未评估", value = ERR_GATE_NOT_FOUND),
                            @ExampleObject(name = "运行不存在", value = ERR_RUN_NOT_FOUND)
                        })),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping("/{runId}")
    public GateView latest(
            @Parameter(description = "运行 ID（POST /api/runs 返回的 id）", example = "15")
            @PathVariable long runId) {
        return gates.latest(runId).orElseThrow(() -> new ApiException(
                ErrorCode.NOT_FOUND,
                "运行 " + runId + " 还没有 Gate 结论，请先调用 POST /api/gates/evaluate",
                Map.of("runId", runId)));
    }
}
