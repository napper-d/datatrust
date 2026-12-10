package com.example.datatrust.lineage;

/**
 * 血缘边类型，对应证据链方向：覆盖 → 执行 → 产出 → 触发发现 → 阻断 Gate。
 */
public enum LineageEdgeKind {
    COVERS,
    EXECUTES,
    PRODUCES,
    RAISES,
    BLOCKS
}
