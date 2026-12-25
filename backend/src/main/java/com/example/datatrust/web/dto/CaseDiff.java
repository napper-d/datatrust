package com.example.datatrust.web.dto;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 一条用例的跨引擎差异视图：同一行数据在 golden 与各引擎里并排展示。
 *
 * <p>{@code diff} 的形状见 {@code docs/contracts.md} §9.1（{@code {summary, rows[]}}）。
 * 前端 {@code toDiffs} 只依赖 {@code caseId} 与 {@code diff} 两个字段。
 */
public record CaseDiff(
        @Schema(description = "查询用例 ID", example = "B01")
        String caseId,
        @Schema(description = "用例标题", example = "年度电影数")
        String title,
        @Schema(type = "object", description = "summary 汇总匹配、缺失、多出和字段差异的行数。rows 最多列出 10 行差异，按引擎标识并排展示实际值与 golden。unavailable 记录无法参与比较的引擎及原因。",
                example = """
                {
                  "caseId": "B01",
                  "goldenVersion": "20261202-sample",
                  "columns": [
                    "year",
                    "entity_count"
                  ],
                  "key": [
                    "year"
                  ],
                  "summary": {
                    "matched": 119,
                    "missing": 0,
                    "extra": 0,
                    "mismatch": 1,
                    "total": 120
                  },
                  "rows": [
                    {
                      "key": "1900",
                      "year": 1900,
                      "golden": {
                        "year": 1900,
                        "entity_count": 1
                      },
                      "postgres": {
                        "year": 1900,
                        "entity_count": 2
                      },
                      "status": "MISMATCH"
                    }
                  ]
                }
                """)
        JsonNode diff
) {
}
