package com.example.datatrust.web.dto;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 一条用例的跨引擎差异视图：同一行数据在 golden 与各引擎里并排展示。
 *
 * <p>{@code diff} 的形状见 {@code docs/contracts.md} §9.1（{@code {summary, rows[]}}）。
 * 前端 {@code toDiffs} 只依赖 {@code caseId} 与 {@code diff} 两个字段。
 */
public record CaseDiff(
        String caseId,
        String title,
        JsonNode diff
) {
}
