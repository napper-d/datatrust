package com.example.datatrust.lineage;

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
        String key,
        String kind,
        String label,
        Map<String, Object> metadata
) {

    public LineageNodeView {
        metadata = metadata == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(metadata));
    }
}
