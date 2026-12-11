package com.example.datatrust.web.dto;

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
public record CreateIssueRequest(
        String title,
        String severity,
        String caseId,
        String engine,
        String description,
        Long runId,
        String actor
) {
}
