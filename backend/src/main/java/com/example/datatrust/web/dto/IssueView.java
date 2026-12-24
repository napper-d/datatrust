package com.example.datatrust.web.dto;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** 问题台账视图。{@code detail} 原样返回 JSON，前端按需渲染。 */
@Schema(description = "问题台账条目（自动建单或人工登记）")
public record IssueView(
        @Schema(description = "问题 ID", example = "9")
        Long id,
        @Schema(description = "关联用例 ID，如 B01；人工登记且未指定时省略", example = "B01")
        String caseId,
        @Schema(description = "关联引擎，如 postgres / hive / neo4j；未指定时省略", example = "hive")
        String engine,
        @Schema(description = "严重级别：HIGH / MEDIUM / LOW", example = "HIGH")
        String severity,
        @Schema(description = "当前状态：OPEN / FIXING / CLOSED / ACCEPTED", example = "OPEN")
        String status,
        @Schema(description = "问题标题", example = "B01 on hive 结果与 golden 不一致")
        String title,
        @Schema(description = "关联的契约版本；尚未绑定运行时省略", example = "20261202")
        String contractVersion,
        @Schema(description = "首次出现的运行 ID；尚未绑定运行时省略", example = "12")
        Long firstSeenRun,
        @Schema(description = "最近一次出现的运行 ID；尚未绑定运行时省略", example = "12")
        Long lastSeenRun,
        @Schema(description = "创建时间（UTC，ISO-8601）", example = "2026-12-23T08:30:00Z")
        Instant createdAt,
        @Schema(description = "最近更新时间（UTC，ISO-8601）；流转或自动同步时刷新", example = "2026-12-23T08:30:00Z")
        Instant updatedAt,
        @Schema(description = "详情 JSON：自动建单含 runId / resultId / caseId / engine / status / rowCount / hasDiff 等；"
                + "人工登记含 source=manual、description 与可选的 caseId / engine / runId",
                type = "object",
                example = "{\"runId\":12,\"resultId\":101,\"caseId\":\"B01\",\"engine\":\"hive\",\"status\":\"FAIL\","
                        + "\"contractVersion\":\"20261202\",\"rowCount\":120,\"truncated\":false,\"hasDiff\":true}")
        JsonNode detail
) {
}
