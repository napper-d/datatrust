package com.example.datatrust.web;

import com.example.datatrust.observation.ObservationService;
import com.example.datatrust.web.dto.ErrorResponse;
import com.example.datatrust.web.dto.ObservationImportResult;
import com.example.datatrust.web.dto.ObservationView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * M3 性能观测入口（契约 docs/contracts.md §7 的两条）。
 *
 * <p>{@code POST /api/observations/import} 的 body 是 bench {@code summary.csv} 原文
 * （Content-Type: text/csv 或 text/plain）；{@code GET /api/compare} 可按 runId / engine / caseId
 * 过滤，返回导入的性能观测。不在这里重跑基准，也不把观测当一致性证据。
 */
@Tag(name = "observations", description = "导入 bench summary.csv 的性能观测并按条件查询")
@RestController
@RequestMapping("/api")
public class ObservationController {

    private static final String CSV_EXAMPLE =
            "engine,query_id,median_ms,min_ms,max_ms,rows,status\n"
                    + "postgres,B01,12.5,10.1,15.2,120,PASS\n"
                    + "hive,B01,831,700,950,120,PASS";

    private static final String IMPORT_RESULT_EXAMPLE =
            "{\"imported\":2,\"source\":\"summary.csv\",\"runId\":12}";

    private static final String OBSERVATION_LIST_EXAMPLE =
            "[{\"id\":11,\"runId\":12,\"source\":\"summary.csv\",\"metrics\":{\"engine\":\"hive\","
                    + "\"caseId\":\"B01\",\"medianMs\":831,\"minMs\":700,\"maxMs\":950,\"rows\":120,"
                    + "\"status\":\"PASS\"},\"createdAt\":\"2026-12-23T08:05:00Z\"}]";

    private static final String ERR_INVALID_REQUEST =
            "{\"code\":\"INVALID_REQUEST\",\"message\":\"summary.csv 至少需要 engine 与 query_id 两列\","
                    + "\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_INTERNAL =
            "{\"code\":\"INTERNAL\",\"message\":\"服务内部错误\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private final ObservationService observations;

    public ObservationController(ObservationService observations) {
        this.observations = observations;
    }

    @Operation(
            summary = "导入 bench summary.csv（text/csv 原文）",
            description = "请求体直接是 bench summary.csv 原始文本，Content-Type 用 text/csv 或 text/plain；"
                    + "表头至少包含 engine 与 query_id（也接受 queryId/caseId/case_id），可选 "
                    + "median_ms/min_ms/max_ms/rows/status，大小写不敏感。每写入一条 observation 返回计数；"
                    + "source 缺省为 summary.csv；runId 可选，用于关联已有运行。空内容、缺表头、缺必需列、"
                    + "行内列数或数字格式不合法返回 400 INVALID_REQUEST。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "导入成功，返回写入行数、source 与关联 runId",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ObservationImportResult.class),
                        examples = @ExampleObject(name = "导入两条观测", value = IMPORT_RESULT_EXAMPLE))),
        @ApiResponse(
                responseCode = "400",
                description = "summary.csv 内容为空、缺表头、缺少 engine/query_id、列数不一致或数值非法（INVALID_REQUEST）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "CSV 缺必需列", value = ERR_INVALID_REQUEST))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL），例如 runId 不存在触发外键约束",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true,
            description = "bench summary.csv 原文（不是 JSON）",
            content = {
                @Content(
                        mediaType = "text/csv",
                        schema = @Schema(type = "string"),
                        examples = @ExampleObject(name = "summary.csv", value = CSV_EXAMPLE)),
                @Content(
                        mediaType = "text/plain",
                        schema = @Schema(type = "string"),
                        examples = @ExampleObject(name = "summary.csv", value = CSV_EXAMPLE))
            })
    @PostMapping("/observations/import")
    public ObservationImportResult importSummary(
            @Parameter(description = "bench summary.csv 原文，表头至少含 engine、query_id", example = CSV_EXAMPLE)
            @RequestBody String csv,
            @Parameter(description = "来源标签，缺省 summary.csv", example = "summary.csv")
            @RequestParam(required = false) String source,
            @Parameter(description = "可选：关联的运行 ID（必须已存在）", example = "12")
            @RequestParam(required = false) Long runId) {
        return observations.importSummaryCsv(csv, source, runId);
    }

    @Operation(
            summary = "性能观测对比视图（按 runId / engine / caseId 过滤）",
            description = "返回已导入的 observation 及其规范化 metrics（engine、caseId、medianMs、minMs、maxMs、"
                    + "rows、status）。三个过滤参数均可选：runId 精确匹配、engine/caseId 大小写不敏感；"
                    + "不传 runId 时按创建时间倒序返回全部。这里只返回导入的性能观测，不含实时 test_result.elapsed_ms，"
                    + "也不把观测当一致性证据。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "性能观测列表（可能为空数组）",
                content = @Content(
                        array = @ArraySchema(schema = @Schema(implementation = ObservationView.class)),
                        examples = @ExampleObject(name = "Hive B01 观测", value = OBSERVATION_LIST_EXAMPLE))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping("/compare")
    public List<ObservationView> compare(
            @Parameter(description = "可选：只返回关联该运行的观测", example = "12")
            @RequestParam(required = false) Long runId,
            @Parameter(description = "可选：按引擎过滤（大小写不敏感），例如 postgres / hive / neo4j", example = "hive")
            @RequestParam(required = false) String engine,
            @Parameter(description = "可选：按用例过滤（大小写不敏感），例如 B01", example = "B01")
            @RequestParam(required = false) String caseId) {
        return observations.compare(runId, engine, caseId);
    }
}
