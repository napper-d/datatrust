package com.example.datatrust.web;

import com.example.datatrust.bootstrap.BootstrapService;
import com.example.datatrust.web.dto.BootstrapJobView;
import com.example.datatrust.web.dto.BootstrapPlanView;
import com.example.datatrust.web.dto.BootstrapRequest;
import com.example.datatrust.web.dto.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 契约包的一键装载（读取 {@code packs/<id>/bootstrap.yaml}，异步执行并返回日志）。
 */
@Tag(name = "packs", description = "契约包就绪检查、一键装载计划与任务（只读检查 + 异步装载，不修改契约文件）")
@RestController
@RequestMapping("/api/packs")
public class BootstrapController {

    private static final String PLAN_EXAMPLE =
            "{\"packId\":\"movie-dw\",\"available\":true,"
                    + "\"description\":\"重建三引擎抽样验收环境（PG movie_dw_sample、Neo4j sample 图、Spark/Hive movie_dw）\","
                    + "\"steps\":["
                    + "{\"id\":\"postgres\",\"loader\":\"pg\",\"description\":\"重建 movie_dw_sample 并导入 sample.sqlite（10 张基础表 + 3 张派生表）\"},"
                    + "{\"id\":\"neo4j\",\"loader\":\"neo4j\",\"description\":\"用 neo4j-admin 全量导入 sample 图 CSV（9 个文件）\"},"
                    + "{\"id\":\"hive\",\"loader\":\"hive\",\"description\":\"必要时导出 sample parquet，再装载 Spark/Hive 的 movie_dw 外部表（10 张表 / 178 分区）\"}],"
                    + "\"defaultDataDir\":\"C:/work/etl-repo\",\"defaultEtlRepo\":\"C:/work/etl-repo\"}";

    private static final String JOB_RUNNING_EXAMPLE =
            "{\"jobId\":\"boot-3f9a1c2e\",\"packId\":\"movie-dw\",\"status\":\"RUNNING\","
                    + "\"startedAt\":\"2026-12-24T02:10:00Z\",\"dataDir\":\"C:/work/etl-repo\","
                    + "\"etlRepo\":\"C:/work/etl-repo\",\"steps\":[\"postgres\",\"neo4j\",\"hive\"],\"force\":false,"
                    + "\"command\":[\"python\",\"-X\",\"utf8\",\"-B\",\"scripts/run_bootstrap.py\",\"--pack\",\"movie-dw\","
                    + "\"--python\",\"python\",\"--powershell\",\"powershell\",\"--data-dir\",\"C:/work/etl-repo\","
                    + "\"--etl-repo\",\"C:/work/etl-repo\"],\"log\":\"\",\"truncated\":false}";

    private static final String JOB_FINISHED_EXAMPLE =
            "{\"jobId\":\"boot-3f9a1c2e\",\"packId\":\"movie-dw\",\"status\":\"SUCCEEDED\",\"exitCode\":0,"
                    + "\"startedAt\":\"2026-12-24T02:10:00Z\",\"finishedAt\":\"2026-12-24T02:11:20Z\","
                    + "\"dataDir\":\"C:/work/etl-repo\",\"etlRepo\":\"C:/work/etl-repo\","
                    + "\"steps\":[\"postgres\",\"neo4j\",\"hive\"],\"force\":false,"
                    + "\"command\":[\"python\",\"-X\",\"utf8\",\"-B\",\"scripts/run_bootstrap.py\",\"--pack\",\"movie-dw\"],"
                    + "\"log\":\"[postgres] OK\\n[neo4j] OK\\n[hive] OK\\n\",\"truncated\":false}";

    private static final String ERR_INVALID_REQUEST =
            "{\"code\":\"INVALID_REQUEST\",\"message\":\"未知步骤：foo（可用步骤：postgres, neo4j, hive）\","
                    + "\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_INVALID_PACK_ID =
            "{\"code\":\"INVALID_REQUEST\",\"message\":\"非法 packId：../movie-dw\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_PACK_NOT_FOUND =
            "{\"code\":\"PACK_NOT_FOUND\",\"message\":\"找不到契约包 nope\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_JOB_NOT_FOUND =
            "{\"code\":\"NOT_FOUND\",\"message\":\"装载任务不存在：boot-00000000\","
                    + "\"details\":{\"jobId\":\"boot-00000000\"},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_STATE_CONFLICT =
            "{\"code\":\"STATE_CONFLICT\",\"message\":\"契约包 movie-dw 正在装载中，请等待当前任务结束\","
                    + "\"details\":{\"jobId\":\"boot-3f9a1c2e\",\"status\":\"RUNNING\"},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_INTERNAL =
            "{\"code\":\"INTERNAL\",\"message\":\"服务内部错误\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private final BootstrapService bootstrap;

    public BootstrapController(BootstrapService bootstrap) {
        this.bootstrap = bootstrap;
    }

    @Operation(summary = "契约包的一键装载计划（步骤、默认数据目录、最近一次任务）",
            description = "读取 packs/<id>/bootstrap.yaml 并返回装载计划：是否可用（available）、步骤列表"
                    + "（id / loader / description）、默认数据目录与 ETL 仓库目录（来自后端配置），以及该契约包最近一次装载任务。"
                    + "没有 bootstrap.yaml 或解析失败时 available=false 并在 message 说明原因，仍返回 200。只读，不启动任务。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "一键装载计划；available=false 时 steps 为空并在 message 给出原因",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = BootstrapPlanView.class),
                        examples = @ExampleObject(name = "movie-dw 装载计划", value = PLAN_EXAMPLE))),
        @ApiResponse(
                responseCode = "400",
                description = "packId 非法（INVALID_REQUEST），例如包含 /、\\ 或 ..",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "非法 packId", value = ERR_INVALID_PACK_ID))),
        @ApiResponse(
                responseCode = "404",
                description = "找不到契约包（PACK_NOT_FOUND）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "契约包不存在", value = ERR_PACK_NOT_FOUND))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping("/{id}/bootstrap")
    public BootstrapPlanView plan(
            @Parameter(description = "契约包目录名，对应 packs/<id>/bootstrap.yaml", example = "movie-dw")
            @PathVariable String id) {
        return bootstrap.plan(id);
    }

    @Operation(summary = "启动一键装载（异步）；用 GET /api/packs/{id}/bootstrap/jobs/{jobId} 轮询进度与日志",
            description = "以仓库根为工作目录异步调用 scripts/run_bootstrap.py，立即返回 RUNNING 状态的任务"
                    + "（jobId 形如 boot-xxxxxxxx），不等待装载结束。请求体可省略：dataDir / etlRepo 为空时沿用配置默认值，"
                    + "相对路径按仓库根解析且必须是已存在的目录；steps 为空表示执行全部步骤，未知步骤返回 400；"
                    + "force=true 透传 --force。同一契约包同时只允许一个运行中任务，重复启动返回 409 STATE_CONFLICT。"
                    + "不直接操作容器，也不修改契约文件。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "任务已启动（status=RUNNING）；用 jobId 轮询进度与日志",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = BootstrapJobView.class),
                        examples = @ExampleObject(name = "任务运行中", value = JOB_RUNNING_EXAMPLE))),
        @ApiResponse(
                responseCode = "400",
                description = "没有可用的 bootstrap.yaml、步骤未知或全为空、目录不存在，或 packId 非法（INVALID_REQUEST）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "未知步骤", value = ERR_INVALID_REQUEST))),
        @ApiResponse(
                responseCode = "404",
                description = "找不到契约包（PACK_NOT_FOUND）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "契约包不存在", value = ERR_PACK_NOT_FOUND))),
        @ApiResponse(
                responseCode = "409",
                description = "该契约包已有运行中的装载任务（STATE_CONFLICT），details 含 jobId 与 status",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "已有任务在运行", value = ERR_STATE_CONFLICT))),
        @ApiResponse(
                responseCode = "500",
                description = "找不到装载入口脚本等内部错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = false,
            description = "可选。所有字段可省略；dataDir 与 etlRepo 为空时沿用配置默认值，steps 为空表示全部步骤",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = BootstrapRequest.class),
                    examples = @ExampleObject(name = "只重导 PostgreSQL 与 Neo4j",
                            value = "{\"dataDir\":\"C:/work/etl-repo\",\"etlRepo\":\"C:/work/etl-repo\","
                                    + "\"steps\":[\"postgres\",\"neo4j\"],\"force\":false}")))
    @PostMapping("/{id}/bootstrap")
    public BootstrapJobView start(
            @Parameter(description = "契约包目录名，对应 packs/<id>/bootstrap.yaml", example = "movie-dw")
            @PathVariable String id,
            @RequestBody(required = false) BootstrapRequest request) {
        return bootstrap.start(id, request);
    }

    @Operation(summary = "一键装载任务的状态与日志",
            description = "按 jobId 查询装载任务的进度与日志。status 为 RUNNING / SUCCEEDED / FAILED；"
                    + "exitCode 在任务结束后给出；log 只保留尾部 200000 个字符，超出时 truncated=true；"
                    + "command 是实际执行的命令。任务只保存在内存里，后端重启后历史任务不可查。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "任务状态与日志",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = BootstrapJobView.class),
                        examples = @ExampleObject(name = "任务成功结束", value = JOB_FINISHED_EXAMPLE))),
        @ApiResponse(
                responseCode = "400",
                description = "packId 非法（INVALID_REQUEST）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "非法 packId", value = ERR_INVALID_PACK_ID))),
        @ApiResponse(
                responseCode = "404",
                description = "契约包不存在（PACK_NOT_FOUND），或装载任务不存在 / 不属于该契约包（NOT_FOUND）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "任务不存在", value = ERR_JOB_NOT_FOUND))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping("/{id}/bootstrap/jobs/{jobId}")
    public BootstrapJobView job(
            @Parameter(description = "契约包目录名", example = "movie-dw")
            @PathVariable String id,
            @Parameter(description = "启动接口返回的任务 ID，形如 boot-xxxxxxxx", example = "boot-3f9a1c2e")
            @PathVariable String jobId) {
        return bootstrap.job(id, jobId);
    }
}
