package com.example.datatrust.web.dto;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** 一条数据可靠性断言的执行结果。{@code actualValue} / {@code evidence} 原样返回 JSON。 */
public record AssertionResultView(
        @Schema(description = "断言结果 ID", example = "53")
        Long id,
        @Schema(description = "规则包中的规则 ID", example = "null_entity_year")
        String ruleId,
        @Schema(description = "规则类型，例如 NULL_RATE 计算空值率", example = "NULL_RATE")
        String ruleType,
        @Schema(description = "检查目标，按规则填写表名或表名.列名", example = "entity.year")
        String target,
        @Schema(description = "规则严重级别", example = "MEDIUM")
        String severity,
        @Schema(description = "PASS 达标，FAIL 违反规则，ERROR 执行出错，SKIPPED 跳过", example = "PASS")
        String status,
        @Schema(type = "object", description = "观测结果。空值率规则返回比率、空值数和展示值，计数规则返回违规数和展示值。",
                example = """
                {
                  "rate": 0.01,
                  "nulls": 50,
                  "value": "1.00%"
                }
                """)
        JsonNode actualValue,
        @Schema(type = "object", description = "执行证据。scope 为 sample 表示抽样库，sampleSize 为样本行数，observed 为观测数。",
                example = """
                {
                  "scope": "sample",
                  "engine": "postgres",
                  "ruleType": "NULL_RATE",
                  "sampleSize": 5000,
                  "observed": 50,
                  "threshold": "≤ 65.00%",
                  "params": {
                    "maxRate": 0.65
                  }
                }
                """)
        JsonNode evidence,
        @Schema(description = "断言结果创建时间（UTC）", example = "2026-12-17T08:30:00Z")
        Instant createdAt
) {
}
