package com.example.datatrust.web;

import com.example.datatrust.catalog.EngineCatalogService;
import com.example.datatrust.web.dto.EngineView;
import com.example.datatrust.web.dto.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 引擎目录。只读：配置来自 {@code packs/{packId}/engines/*.yaml}，启动时自动注册。
 */
@Tag(name = "engines", description = "已注册的查询引擎目录（来自 packs/{packId}/engines/*.yaml，只读）")
@RestController
@RequestMapping("/api/engines")
public class EngineController {

    private static final String ENGINE_LIST_EXAMPLE =
            "[{\"id\":1,\"name\":\"postgres\",\"type\":\"JDBC\",\"language\":\"SQL\",\"enabled\":true,"
                    + "\"config\":{\"dataset\":\"movie_dw_sample\",\"dialect\":\"postgres\","
                    + "\"url\":\"jdbc:postgresql://localhost:5432/movie_dw_sample\",\"username\":\"datatrust\","
                    + "\"passwordRef\":\"${POSTGRES_PASSWORD}\",\"owner\":\"M2\",\"readOnly\":true,"
                    + "\"timeoutMs\":60000,\"maxRows\":10000},\"createdAt\":\"2026-12-23T08:00:00Z\"}]";

    private static final String ERR_INTERNAL =
            "{\"code\":\"INTERNAL\",\"message\":\"服务内部错误\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private final EngineCatalogService engines;

    public EngineController(EngineCatalogService engines) {
        this.engines = engines;
    }

    @Operation(summary = "已注册的引擎（来自 pack，按名称排序）",
            description = "返回启动时从 packs/{packId}/engines/*.yaml 幂等注册到 engine_profile 的引擎，按名称排序。"
                    + "config 只含非敏感字段，密码保存占位符原文（passwordRef）；该端点只读，不测试连接，"
                    + "也不提供新增或修改引擎的入口（pack 是唯一配置来源）。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "已注册引擎列表（可能为空数组）",
                content = @Content(
                        array = @ArraySchema(schema = @Schema(implementation = EngineView.class)),
                        examples = @ExampleObject(name = "PostgreSQL 引擎", value = ENGINE_LIST_EXAMPLE))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping
    public List<EngineView> list() {
        return engines.list();
    }
}
