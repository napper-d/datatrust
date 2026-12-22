# report — 报告渲染与导出

> Owner：**M1** ｜ 更新：2026-12-22（A2）

## 职责

- `ReportRenderer` SPI：输入一次运行的聚合模型 `ReportModel`，输出报告文本。
- `ReportService`：按 `runId` 聚合本次运行的 `test_result`、`assertion_result`、`gate_result` 与关联 `issue`，选择渲染器，并把结果 upsert 到 `report` 表（`UNIQUE (run_id, format)`，每个运行 + 格式只保留一行快照）。
- `ReportController`：`GET /api/reports/{runId}?format=json|md`（默认 `json`）。
  - JSON → `application/json;charset=UTF-8`；Markdown → `text/markdown;charset=UTF-8`。
  - `Content-Disposition: attachment; filename="datatrust-run-<runId>.<format>"`。
  - 未知运行 → 404 `NOT_FOUND`；非法 `format` → 400 `INVALID_REQUEST`（`details.allowed = ["json", "md"]`）。
- 前端：运行抽屉底部与证据页右上角的「导出 JSON」/「导出 Markdown」调用该端点并下载文件。

## 当前格式（v1，仅两种）

| 格式 | 渲染器 | 内容 |
|---|---|---|
| `json` | `JsonReportRenderer` | 顶层 `schemaVersion(1.0) / generatedAt / run / gate / summary / conformance / reliability / issues / notes` |
| `md` | `MarkdownReportRenderer` | 标题 `DataTrust 验收报告 · 运行 #<id>`、元信息表、结论摘要、一致性结果、可靠性断言、关联问题单、报告范围说明 |

字段与 Markdown 章节的权威定义见 [`docs/contracts.md`](../../../../../../../../docs/contracts.md) §9.8；手动验收步骤见 [`docs/test-flow.md`](../../../../../../../../docs/test-flow.md) §3。

## 范围与原则

- 粒度：**一次运行**，不跨运行汇总。
- 每次导出按当前数据重新渲染，并覆盖 `report` 表中同一 `(run_id, format)` 行；不追加历史版本。
- 证据来源如实记录 `LIVE / RECORDED / SYNTHETIC`，不把 `RECORDED` 写成 `LIVE`；`SYNTHETIC` 不得进入验收运行。
- 未评估 Gate 的运行也可导出：`gate` 为 `null`，Markdown 写「尚未评估」。
- 报告只陈述事实：通过、失败、错误、跳过、证据来源、Gate 结论与理由。

## 明确不做

- 证据包 ZIP、原始差异明细导出、性能观测（observation）导出。
- PDF、CSV 摘要、JUnit XML（`ReportRenderer` 预留了扩展点，但当前只注册 `json` / `md`）。
- 导出目录 `out/reports/{runId}/`（改为落元数据库 `report` 表；下载由浏览器/客户端处理）。

## 测试

- `ReportServiceTest`：默认 JSON、Markdown 重渲染并更新同一行、非法格式 400、未知运行 404。
- `MarkdownReportRendererTest`：表格转义、Gate 理由与问题单截断、空报告降级。
- `SuiteAndRunApiTest`：端到端导出 JSON/Markdown 的响应头与内容、重复导出只保留一行、404/400。

## 相关

- [Gate](../gate/README.md)
- [契约](../../../../../../../../docs/contracts.md)
