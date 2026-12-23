package com.example.datatrust.lineage;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 血缘节点的读侧视图。
 *
 * @param key      形如 {@code contract:B05}、{@code table:product}
 * @param kind     节点类型
 * @param label    展示名称
 * @param metadata 附加信息，例如实现路径、状态
 */
public record LineageNodeView(
        @Schema(description = "节点键，可作为影响查询的 nodeId", example = "impl:B05:neo4j")
        String key,
        @Schema(description = "节点类型，取值为 table、contract、impl、run、diff、finding 或 gate", example = "impl")
        String kind,
        @Schema(description = "用于图中展示的名称", example = "B05:neo4j")
        String label,
        @Schema(description = "随节点类型变化的证据，例如实现文件路径、运行 ID 或门禁结论")
        Map<String, Object> metadata
) {

    public LineageNodeView {
        metadata = metadata == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(metadata));
    }
}
