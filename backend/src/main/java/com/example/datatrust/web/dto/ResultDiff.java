package com.example.datatrust.web.dto;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 一条失败结果的差异，用于差异页定位。{@code diff} 原样返回比较层写入的 JSON。
 */
public record ResultDiff(
        Long resultId,
        String caseId,
        String engine,
        JsonNode diff
) {
}
