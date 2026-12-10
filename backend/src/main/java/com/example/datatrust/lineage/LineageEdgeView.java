package com.example.datatrust.lineage;

/**
 * 血缘边的读侧视图。
 *
 * @param from 起点 key
 * @param to   终点 key
 * @param kind 边类型，见 {@link LineageEdgeKind}
 */
public record LineageEdgeView(String from, String to, String kind) {
}
