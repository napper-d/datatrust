package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 人工登记测试发现。
 *
 * <p>自动建单来自失败的 {@code test_result}；这个入口用于记录人工在评审或演示中
 * 发现、但还没有对应运行结果的问题。手工问题不写 {@code dedup_key}，
 * 因此不会被 {@code IssueReconciler} 自动关闭。
 *
 * @param title       标题，必填
 * @param severity    HIGH / MEDIUM / LOW，缺省 MEDIUM
 * @param caseId      关联用例，如 B01；必须已在套件里导入
 * @param engine      postgres / hive / neo4j，可选
 * @param description 描述，写入 {@code detail.description}
 * @param runId       绑定运行，可选；提供时写入首次/最近运行与契约版本
 * @param actor       操作者，写入 {@code issue_event.actor}
 */
@Schema(description = "人工登记测试发现的请求体；只有 title 必填")
public record CreateIssueRequest(
        @Schema(description = "问题标题，必填，1–200 字符", example = "演示时发现均分精度偏差")
        String title,
        @Schema(description = "严重级别：HIGH / MEDIUM / LOW，省略时为 MEDIUM", example = "MEDIUM")
        String severity,
        @Schema(description = "关联用例 ID（如 B01）；提供时必须已在套件中导入", example = "B01")
        String caseId,
        @Schema(description = "关联引擎（postgres / hive / neo4j）；提供时必须已注册", example = "hive")
        String engine,
        @Schema(description = "问题描述，写入 detail.description", example = "演示时发现均分精度偏差")
        String description,
        @Schema(description = "关联运行 ID；提供时运行必须存在，并写入首次/最近运行与契约版本", example = "15")
        Long runId,
        @Schema(description = "操作者，写入流转事件；省略时为 unknown", example = "M1")
        String actor
) {
}
