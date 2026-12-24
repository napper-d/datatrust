package com.example.datatrust.web;

import com.example.datatrust.suite.PackStatusService;
import com.example.datatrust.web.dto.ErrorResponse;
import com.example.datatrust.web.dto.PackStatusView;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 契约包就绪检查。只读，不写库，也不改磁盘。
 */
@Tag(name = "packs", description = "契约包就绪检查、一键装载计划与任务（只读检查 + 异步装载，不修改契约文件）")
@RestController
@RequestMapping("/api/packs")
public class PackController {

    private static final String PACK_STATUS_EXAMPLE =
            "{\"id\":\"movie-dw\",\"path\":\"packs/movie-dw\",\"version\":\"20261202\",\"cases\":17,"
                    + "\"implementations\":33,\"imported\":true,\"suiteId\":1,"
                    + "\"checks\":[{\"label\":\"suite.yaml\",\"status\":\"OK\",\"detail\":\"17 用例 · 33 实现 · v20261202\"},"
                    + "{\"label\":\"golden\",\"status\":\"OK\",\"detail\":\"19/19 个 golden 文件存在\"},"
                    + "{\"label\":\"rules.yaml\",\"status\":\"OK\",\"detail\":\"数据质量规则已提供\"}],"
                    + "\"missing\":[],\"missingTotal\":0}";

    private static final String ERR_INVALID_PACK_ID =
            "{\"code\":\"INVALID_REQUEST\",\"message\":\"非法 packId：../movie-dw\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_PACK_NOT_FOUND =
            "{\"code\":\"PACK_NOT_FOUND\",\"message\":\"找不到契约包 nope\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_INTERNAL =
            "{\"code\":\"INTERNAL\",\"message\":\"服务内部错误\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private final PackStatusService packs;

    public PackController(PackStatusService packs) {
        this.packs = packs;
    }

    @Operation(summary = "packs/ 下所有契约包及其文件就绪情况",
            description = "列出 packs/ 下所有含 suite.yaml 的目录并逐项检查：suite.yaml 是否可解析、golden 文件、"
                    + "查询实现文件、rules.yaml、engines/*.yaml、bootstrap.yaml 与是否已导入为套件。"
                    + "只读检查，不写库也不改磁盘；missing 最多列出 12 条，missingTotal 是完整缺失数。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "契约包就绪状态列表（packs/ 下没有可用契约包时为空数组）",
                content = @Content(
                        array = @ArraySchema(schema = @Schema(implementation = PackStatusView.class)),
                        examples = @ExampleObject(name = "movie-dw 就绪", value = "[" + PACK_STATUS_EXAMPLE + "]"))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping
    public List<PackStatusView> list() {
        return packs.list();
    }

    @Operation(summary = "单个契约包的就绪情况",
            description = "只读检查一个契约包：文件齐备情况、用例/实现数量、是否已导入为套件。"
                    + "未知 packId 返回 404 PACK_NOT_FOUND；packId 含路径分隔符或 .. 等非法字符返回 400 INVALID_REQUEST。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "契约包就绪状态",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = PackStatusView.class),
                        examples = @ExampleObject(name = "movie-dw 就绪", value = PACK_STATUS_EXAMPLE))),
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
    @GetMapping("/{id}")
    public PackStatusView one(
            @Parameter(description = "契约包目录名，对应 packs/<id>/suite.yaml", example = "movie-dw")
            @PathVariable String id) {
        return packs.inspect(id);
    }
}
