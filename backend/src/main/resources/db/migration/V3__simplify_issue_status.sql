-- 简化问题生命周期为 4 态。
-- 依据 2026-12-10 决策：TRIAGED / VERIFIED 合并进 FIXING，WONTFIX 与 ACCEPTED 语义重叠，删除。
-- 定性、修复提交、等待复测等信息写入 issue.detail 或 issue_event.note，不再占用状态位。

ALTER TABLE issue DROP CONSTRAINT issue_status_check;

ALTER TABLE issue ADD CONSTRAINT issue_status_check
    CHECK (status IN ('OPEN', 'FIXING', 'CLOSED', 'ACCEPTED'));
