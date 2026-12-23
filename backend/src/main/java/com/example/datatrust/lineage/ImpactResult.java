package com.example.datatrust.lineage;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 影响分析结果。
 *
 * @param root      起点 key
 * @param nodes     受影响的下游节点
 * @param edges     节点之间的边
 * @param truncated 是否因深度限制被截断
 */
public record ImpactResult(
        @Schema(description = "查询起点键，单独返回", example = "contract:B05")
        String root,
        @Schema(description = "按广度优先顺序排列的下游节点，不重复列出起点")
        List<LineageNodeView> nodes,
        @Schema(description = "遍历范围内的有向边，包含从起点出发的边")
        List<LineageEdgeView> edges,
        @Schema(description = "深度上限阻止了对新节点的访问时为 true", example = "false")
        boolean truncated
) {

    public ImpactResult {
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        edges = edges == null ? List.of() : List.copyOf(edges);
    }
}
