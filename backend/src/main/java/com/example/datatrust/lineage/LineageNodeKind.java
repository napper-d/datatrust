package com.example.datatrust.lineage;

/**
 * 血缘节点类型。表（{@link #TABLE}）是背景输入，不作为证据链主方向。
 */
public enum LineageNodeKind {
    CONTRACT,
    IMPL,
    RUN,
    DIFF,
    FINDING,
    GATE,
    TABLE
}
