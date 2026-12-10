# issue — 问题台账

> Owner：**M1**

## 职责

- `Issue` 实体与状态机。
- 自动建单：断言失败、查询差异、性能超预算。
- 去重：同一 `run + case + engine + rule` 不重复建单。
- Markdown 导出（`ISS-*.md`），与 ETL `governance/issues/` 格式兼容。
- 提供 `GET /api/issues`、`PATCH /api/issues/{id}`。

## 状态机（4 态）

```text
OPEN ──▶ FIXING ──▶ CLOSED
  │                    │
  ├──▶ ACCEPTED        │
  │                    │
  └◀──── 回归再次失败 ──┘
```

- `FIXING` 合并了“已定性”和“待复测”：定性、提交、复测信息写 `detail` 或 `issue_event.note`。
- 运行 PASS 时，`OPEN`/`FIXING` 自动转 `CLOSED`，记录 runId。
- 运行 FAIL 时，只有 `CLOSED` 自动重开为 `OPEN`；`ACCEPTED` 保持豁免。
- 每次流转记录操作者、时间、理由。
- 不删除历史问题，只改状态。

## 字段

`severity`（CRITICAL / HIGH / MEDIUM / LOW）、`status`、`title`、`detail`（JSONB）、
`run_id`、`result_id`、`created_at`、`updated_at`。

## 第一周

- D5：实体 + 状态机 + 自动建单骨架。

## DoD

- 断言失败能自动建单。
- 状态流转有测试。
- Markdown 导出可读、可归档。

## 相关

- [断言](../assertion/README.md)
- [Gate](../gate/README.md)
