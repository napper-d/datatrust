# issue — 问题台账

> Owner：**M2**

## 职责

- `Issue` 实体与状态机。
- 自动建单：断言失败、查询差异、性能超预算。
- 去重：同一 `run + case + engine + rule` 不重复建单。
- Markdown 导出（`ISS-*.md`），与 ETL `governance/issues/` 格式兼容。
- 提供 `GET /api/issues`、`PATCH /api/issues/{id}`。

## 状态机

```text
OPEN ──▶ TRIAGED ──▶ FIXING ──▶ VERIFYING ──▶ CLOSED
  │                                  │
  └──────────▶ WONTFIX ◀─────────────┘
```

- 每次流转记录操作者、时间、理由。
- `CLOSED` 必须关联一次验证运行。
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
