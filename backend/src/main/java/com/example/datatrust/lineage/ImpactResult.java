package com.example.datatrust.lineage;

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
        String root,
        List<LineageNodeView> nodes,
        List<LineageEdgeView> edges,
        boolean truncated
) {

    public ImpactResult {
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        edges = edges == null ? List.of() : List.copyOf(edges);
    }
}
