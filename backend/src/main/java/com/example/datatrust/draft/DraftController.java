package com.example.datatrust.draft;

import static com.example.datatrust.draft.ContractDraft.invalid;

import com.example.datatrust.web.dto.ErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "query-draft",
        description = "AI 辅助生成查询草稿（仅 movie-dw）：只读检查 + EXPLAIN，不写 pack、不导入、不执行、不生成 golden")
@RestController
@RequestMapping("/api/packs/movie-dw/query-draft")
class DraftController {
    private static final String STATUS_EXAMPLE = "{\"enabled\":true}";

    private static final String DRAFT_REQUEST_EXAMPLE =
            "{\"requirement\":\"统计电影总数，按作品 ID 去重，输出 movie_count\","
                    + "\"engines\":[\"postgres\",\"hive\",\"neo4j\"]}";

    private static final String ERR_DISABLED =
            "{\"code\":\"INVALID_REQUEST\",\"message\":\"未配置 DeepSeek，仍可手动导入契约。\","
                    + "\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_INTERNAL =
            "{\"code\":\"INTERNAL\",\"message\":\"服务内部错误\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    @Schema(description = "查询草稿请求：业务需求与目标引擎列表")
    record Input(
            @Schema(description = "业务需求，1 到 1000 字；只向模型提交需求与白名单内的标识符，不要输入敏感数据",
                    example = "统计电影总数，按作品 ID 去重，输出 movie_count")
            String requirement,
            @Schema(description = "目标引擎列表，至少 1 个、最多 3 个且不可重复：postgres / hive / neo4j",
                    example = "[\"postgres\",\"hive\",\"neo4j\"]")
            List<String> engines) {
    }

    private final NativeCatalog catalog;
    private final DraftModel model;
    private final ObjectMapper json;

    DraftController(NativeCatalog catalog, DraftModel model, ObjectMapper json) {
        this.catalog = catalog;
        this.model = model;
        this.json = json;
    }

    @Operation(summary = "查询草稿是否可用（是否配置 DeepSeek）",
            description = "返回 {\"enabled\":true|false}，表示后端是否配置了 DeepSeek 密钥与模型"
                    + "（环境变量 DATATRUST_AGENT_KEY 与 DATATRUST_AGENT_MODEL）。不调用模型；"
                    + "enabled=false 时仍可手动导入契约、运行与导出报告，POST 草稿接口会返回 400 INVALID_REQUEST。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "草稿功能开关",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(type = "object", example = STATUS_EXAMPLE),
                        examples = @ExampleObject(name = "已配置 DeepSeek", value = STATUS_EXAMPLE))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping
    Map<String,Boolean> status() {
        return Map.of("enabled", model.enabled());
    }

    @Operation(summary = "生成查询草稿并下载 ZIP（仅 movie-dw）",
            description = "把业务需求与实时结构白名单提交给 DeepSeek 生成一条只读查询用例草稿，严格校验、白名单检查并逐库 EXPLAIN"
                    + "通过后，返回内存中的 ZIP（queries/<engine>/<id>.sql 或 .cypher、suite.yaml 片段、README.md），"
                    + "带 Content-Disposition: attachment; filename=movie-dw-draft.zip 与 Cache-Control: no-store。"
                    + "需求 1 到 1000 字；engines 至少 1 个、最多 3 个且不可重复（postgres / hive / neo4j）。"
                    + "每次提交调用一次模型（超时 45 秒，不自动重试）；未配置 DeepSeek、参数非法、模型输出不合规或预检失败"
                    + "均返回 400 INVALID_REQUEST。草稿不写 pack、不导入、不执行、不生成 golden、不触发运行或 Gate；"
                    + "请人工核对统计口径、比较键与表依赖，并用独立来源准备 golden。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "查询草稿 ZIP（application/zip，内存生成，不落盘）",
                content = @Content(
                        mediaType = "application/zip",
                        schema = @Schema(type = "string", format = "binary"))),
        @ApiResponse(
                responseCode = "400",
                description = "未配置 DeepSeek、需求为空或超过 1000 字、engines 为空/超过 3 个/含非法或重复引擎、"
                        + "模型服务不可用或输出不合规、预检失败（INVALID_REQUEST）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "未配置 DeepSeek", value = ERR_DISABLED))),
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
            description = "业务需求与目标引擎列表",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = Input.class),
                    examples = @ExampleObject(name = "三引擎草稿", value = DRAFT_REQUEST_EXAMPLE)))
    @PostMapping
    ResponseEntity<byte[]> download(@RequestBody Input input) throws IOException {
        if (!model.enabled()) throw invalid("未配置 DeepSeek，仍可手动导入契约。");
        if (input.requirement()==null || input.requirement().isBlank() || input.requirement().length()>1000)
            throw invalid("请输入 1 到 1000 字的需求。");
        var targets = input.engines();
        if (targets==null || targets.isEmpty() || targets.size()>3 || targets.stream().anyMatch(Objects::isNull)
                || !Set.of("postgres","hive","neo4j").containsAll(targets)
                || new HashSet<>(targets).size()!=targets.size()) throw invalid("请选择有效的目标引擎。");

        var schemas = new LinkedHashMap<String,NativeCatalog.Schema>();
        targets.forEach(engine -> schemas.put(engine, catalog.inspect(engine)));
        var draft = model.generate(input.requirement(), schemas);
        var tables = new TreeSet<String>();
        var graph = new TreeSet<String>();
        for (String engine : targets) {
            var guard = new NativeGuard(engine, schemas.get(engine), draft.queries().get(engine));
            for (String dep : guard.check(draft.columns(),draft.keys())) {
                if (engine.equals("neo4j")) graph.add(dep.substring(dep.indexOf(':')+1));
                else tables.add(dep);
            }
        }
        draft.queries().forEach(catalog::explain);
        return ResponseEntity.ok().header("Content-Type","application/zip")
                .header("Content-Disposition","attachment; filename=movie-dw-draft.zip")
                .header("Cache-Control","no-store")
                .body(ContractDraft.export(draft, tables.isEmpty() ? graph : tables, json));
    }
}
