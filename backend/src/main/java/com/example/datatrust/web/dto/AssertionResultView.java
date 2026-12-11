package com.example.datatrust.web.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;

/** 一条数据可靠性断言的执行结果。{@code actualValue} / {@code evidence} 原样返回 JSON。 */
public record AssertionResultView(
        Long id,
        String ruleId,
        String ruleType,
        String target,
        String severity,
        String status,
        JsonNode actualValue,
        JsonNode evidence,
        Instant createdAt
) {
}
