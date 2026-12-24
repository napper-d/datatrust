package com.example.datatrust.web;

import com.example.datatrust.suite.SuiteImportService;
import com.example.datatrust.web.dto.ErrorResponse;
import com.example.datatrust.web.dto.QueryCaseView;
import com.example.datatrust.web.dto.SuiteImportResult;
import com.example.datatrust.web.dto.SuiteSummary;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 套件导入与查询。导入是幂等的：同一 {@code dataset + name + version} 只更新结构。
 */
@Tag(name = "suites", description = "从契约包导入套件，以及已导入套件与查询契约目录的只读查询")
@RestController
@RequestMapping("/api/suites")
public class SuiteController {

    private static final String IMPORT_RESULT_EXAMPLE =
            "{\"suiteId\":1,\"name\":\"movie-dw\",\"version\":\"20261202\",\"datasetId\":1,"
                    + "\"cases\":17,\"implementations\":33,\"created\":false}";

    private static final String SUITE_LIST_EXAMPLE =
            "[{\"id\":1,\"name\":\"movie-dw\",\"version\":\"20261202\",\"dataset\":\"movie_dw\","
                    + "\"cases\":17,\"implementations\":33,\"createdAt\":\"2026-12-23T08:00:00Z\"}]";

    private static final String CASE_LIST_EXAMPLE =
            "[{\"id\":1,\"queryId\":\"B01\",\"title\":\"年度电影数\",\"tier\":\"core\",\"severity\":\"HIGH\","
                    + "\"engines\":[\"postgres\",\"hive\",\"neo4j\"],\"owners\":[\"M2\",\"M3\",\"M4\"],"
                    + "\"output\":[\"year\",\"entity_count\"],\"golden\":\"golden/B01.json\","
                    + "\"implementations\":3,\"params\":{\"year_from\":1900,\"year_to\":2030},"
                    + "\"tables\":[\"entity\"]}]";

    private static final String ERR_INVALID_SUITE =
            "{\"code\":\"INVALID_SUITE\",\"message\":\"suite.yaml 校验失败：1 个问题\","
                    + "\"details\":{\"problems\":[\"cases[0].queryId 不能为空\"]},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_INVALID_REQUEST =
            "{\"code\":\"INVALID_REQUEST\",\"message\":\"存在多个契约包，请显式指定 packId：[movie-dw, other]\","
                    + "\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_PACK_NOT_FOUND =
            "{\"code\":\"PACK_NOT_FOUND\",\"message\":\"找不到契约包 nope\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_MISSING_GOLDEN =
            "{\"code\":\"CONTRACT_VIOLATION\",\"message\":\"用例 B01 的 golden 不存在：packs/movie-dw/golden/B01.json\","
                    + "\"details\":{\"caseId\":\"B01\",\"path\":\"packs/movie-dw/golden/B01.json\"},"
                    + "\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_SUITE_NOT_FOUND =
            "{\"code\":\"NOT_FOUND\",\"message\":\"套件不存在：999\",\"details\":{\"suiteId\":999},"
                    + "\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_TYPE_MISMATCH =
            "{\"code\":\"INVALID_REQUEST\",\"message\":\"参数类型错误：id\",\"details\":{\"parameter\":\"id\"},"
                    + "\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_INTERNAL =
            "{\"code\":\"INTERNAL\",\"message\":\"服务内部错误\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private final SuiteImportService suites;

    public SuiteController(SuiteImportService suites) {
        this.suites = suites;
    }

    @Operation(summary = "从 packs/{packId}/suite.yaml 导入套件",
            description = "读取 packs/{packId}/suite.yaml 并幂等导入元数据库：同一 dataset + name + version 重复导入"
                    + "只更新结构（created=false），版本变化会新建套件，历史运行仍指向旧版本。packId 省略时，"
                    + "packs/ 下只有一个契约包则自动选择；多个返回 400 INVALID_REQUEST；没有可用契约包返回 404 PACK_NOT_FOUND。"
                    + "导入前校验 suite.yaml 与所有 golden 文件：结构非法返回 400 INVALID_SUITE（details.problems），"
                    + "缺少 golden 返回 422 CONTRACT_VIOLATION（details.caseId / path）。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "导入成功；created 表示是否新建套件（重复导入同一版本为 false）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = SuiteImportResult.class),
                        examples = @ExampleObject(name = "重复导入 movie-dw", value = IMPORT_RESULT_EXAMPLE))),
        @ApiResponse(
                responseCode = "400",
                description = "suite.yaml 校验失败（INVALID_SUITE，details.problems），或存在多个契约包却未指定 packId / packId 非法（INVALID_REQUEST）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = {
                            @ExampleObject(name = "suite.yaml 校验失败", value = ERR_INVALID_SUITE),
                            @ExampleObject(name = "多个契约包未指定 packId", value = ERR_INVALID_REQUEST)
                        })),
        @ApiResponse(
                responseCode = "404",
                description = "找不到契约包（PACK_NOT_FOUND）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "契约包不存在", value = ERR_PACK_NOT_FOUND))),
        @ApiResponse(
                responseCode = "422",
                description = "用例声明的 golden 文件不存在（CONTRACT_VIOLATION），details 含 caseId 与 path",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "缺少 golden", value = ERR_MISSING_GOLDEN))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @PostMapping("/import")
    public SuiteImportResult importPack(
            @Parameter(description = "契约包目录名，对应 packs/<packId>/suite.yaml；省略时仅在 packs/ 下只有一个契约包时自动选择",
                    example = "movie-dw")
            @RequestParam(required = false) String packId) {
        return suites.importPack(packId);
    }

    @Operation(summary = "已导入的套件列表，按导入时间倒序",
            description = "返回元数据库里已导入的套件摘要（用例数、实现项数、数据集名与导入时间），按导入时间倒序；"
                    + "尚未导入过任何套件时为空数组。只读，不访问 packs/ 目录。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "套件摘要列表（可能为空数组）",
                content = @Content(
                        array = @ArraySchema(schema = @Schema(implementation = SuiteSummary.class)),
                        examples = @ExampleObject(name = "movie-dw 套件", value = SUITE_LIST_EXAMPLE))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping
    public List<SuiteSummary> list() {
        return suites.list();
    }

    @Operation(summary = "套件里的查询契约目录",
            description = "按 queryId 升序返回套件里的查询契约：声明的引擎实现、owners、输出列、golden 路径、参数与逻辑输入表。"
                    + "套件不存在返回 404 NOT_FOUND；id 不是整数返回 400 INVALID_REQUEST。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "查询契约列表（套件没有用例时为空数组）",
                content = @Content(
                        array = @ArraySchema(schema = @Schema(implementation = QueryCaseView.class)),
                        examples = @ExampleObject(name = "B01 契约", value = CASE_LIST_EXAMPLE))),
        @ApiResponse(
                responseCode = "400",
                description = "id 不是整数（INVALID_REQUEST）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "参数类型错误", value = ERR_TYPE_MISMATCH))),
        @ApiResponse(
                responseCode = "404",
                description = "套件不存在（NOT_FOUND），details.suiteId 为请求的 ID",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "套件不存在", value = ERR_SUITE_NOT_FOUND))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping("/{id}/cases")
    public List<QueryCaseView> cases(
            @Parameter(description = "套件导入后返回的数字 ID", example = "1")
            @PathVariable long id) {
        return suites.cases(id);
    }
}
