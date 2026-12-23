package com.example.datatrust.web;

import com.example.datatrust.lineage.CoverageMatrix;
import com.example.datatrust.lineage.ImpactResult;
import com.example.datatrust.lineage.LineageService;
import com.example.datatrust.web.dto.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "lineage", description = "测试证据血缘、覆盖矩阵与下游影响。只读平台 PostgreSQL，不要求 Neo4j 在线。")
@ApiResponse(responseCode = "500", description = "读取或处理平台证据时发生内部错误",
        content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(value = """
                        {"code":"INTERNAL","message":"服务内部错误","details":{},"traceId":"38ae902c"}
                        """)))
@RestController
public class LineageController {
    private final LineageService lineage;

    public LineageController(LineageService lineage) {
        this.lineage = lineage;
    }

    @Operation(summary = "查询套件的契约覆盖矩阵",
            description = "按契约和引擎查看实现声明与最近一次结果。MISSING 表示未声明，PENDING 表示已声明但尚无结果。"
                    + "未知套件返回空矩阵。")
    @ApiResponse(responseCode = "200", description = "按契约 ID、引擎名两级索引的覆盖矩阵",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = CoverageMatrix.class),
                    examples = @ExampleObject(name = "覆盖矩阵节选", value = """
                            {
                              "contracts":["B03","B05"], "engines":["hive","neo4j"],
                              "cells":{
                                "B03":{"hive":{"covered":true,"status":"PASS","resultId":40},
                                       "neo4j":{"covered":false,"status":"MISSING"}},
                                "B05":{"hive":{"covered":true,"status":"PENDING"},
                                       "neo4j":{"covered":true,"status":"PASS","resultId":42}}
                              }
                            }
                            """)))
    @GetMapping("/api/lineage/coverage/{suiteId}")
    public CoverageMatrix coverage(
            @Parameter(description = "套件导入后返回的数字 ID", example = "1")
            @PathVariable long suiteId) {
        return lineage.coverage(suiteId);
    }

    @Operation(summary = "导出套件的 Mermaid 证据图",
            description = "返回可复制到 Mermaid 渲染器的流程图源码，包含套件声明及已有的执行证据。"
                    + "未知套件仅返回 flowchart LR 图头。")
    @ApiResponse(responseCode = "200", description = "UTF-8 编码的 Mermaid 纯文本",
            content = @Content(mediaType = "text/plain;charset=UTF-8", schema = @Schema(implementation = String.class),
                    examples = @ExampleObject(name = "表与契约的关联节选", value = """
                            flowchart LR
                              n0["contract: B01"]
                              n1["table: entity"]
                              n1 -->|COVERS| n0
                            """)))
    @GetMapping(value = "/api/lineage/mermaid/{suiteId}", produces = "text/plain;charset=UTF-8")
    public String mermaid(
            @Parameter(description = "套件导入后返回的数字 ID", example = "1")
            @PathVariable long suiteId) {
        return lineage.toMermaid(suiteId);
    }

    @Operation(summary = "查询节点的下游影响",
            description = "沿下游边广度优先遍历。表、契约和实现取最新套件，执行、差异和自动登记的问题按结果 ID 追溯历史证据。"
                    + "未知节点保留 root，节点和边列表为空。")
    @ApiResponse(responseCode = "200", description = "下游节点、关联边和深度截断标记",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ImpactResult.class),
                    examples = @ExampleObject(name = "问题 9 阻断了运行 7 的门禁", value = """
                            {
                              "root":"finding:9",
                              "nodes":[{"key":"gate:12","kind":"gate","label":"#7 BLOCK",
                                        "metadata":{"runId":7,"decision":"BLOCK"}}],
                              "edges":[{"from":"finding:9","to":"gate:12","kind":"BLOCKS"}],
                              "truncated":false
                            }
                            """)))
    @ApiResponse(responseCode = "400", description = "maxDepth 无法解析为非负的 32 位整数",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class),
                    examples = @ExampleObject(value = """
                            {"code":"INVALID_REQUEST","message":"maxDepth 必须是非负整数","details":{},"traceId":"6f1c2a9b"}
                            """)))
    @GetMapping("/api/lineage/{nodeId}/impact")
    public ImpactResult impact(
            @Parameter(description = "起点键，例如 contract:B05、table:product 或 finding:9", example = "contract:B05")
            @PathVariable String nodeId,
            @Parameter(description = "最大下游深度，默认 6。0 表示不展开，负数或非法整数返回 400。", example = "6")
            @RequestParam(defaultValue = "6") String maxDepth) {
        int depth;
        try {
            depth = Integer.parseInt(maxDepth);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("maxDepth 必须是非负整数");
        }
        if (depth < 0) throw new IllegalArgumentException("maxDepth 必须是非负整数");
        return lineage.impact(nodeId, depth);
    }
}
