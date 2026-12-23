package com.example.datatrust.lineage;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 血缘边的读侧视图。
 *
 * @param from 起点 key
 * @param to   终点 key
 * @param kind 边类型，见 {@link LineageEdgeKind}
 */
public record LineageEdgeView(
        @Schema(description = "有向边的起点键", example = "contract:B05")
        String from,
        @Schema(description = "有向边的终点键", example = "impl:B05:neo4j")
        String to,
        @Schema(description = "边类型，区分覆盖、执行、产出、登记问题与阻断", example = "COVERS")
        String kind
) {
}
