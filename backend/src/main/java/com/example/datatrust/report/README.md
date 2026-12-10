# report — 报告渲染与导出

> Owner：**M1**（SPI / 通用渲染）；**M2**（质量报告渲染）

## 职责

- `ReportRenderer` SPI：输入一次运行的聚合结果，输出报告。
- 格式：`quality_report.json`、Markdown、CSV 摘要、JUnit XML。
- 质量报告与 ETL `docs/05` 的 schema 兼容，便于回填。
- 报告元数据：数据版本、引擎版本、查询版本、运行时间、Gate 结论。
- 导出目录由配置决定，默认 `out/reports/{runId}/`。

## 产物

| 文件 | 内容 |
|---|---|
| `quality_report.json` | 24 项断言 + 查询一致性摘要 |
| `comparison_summary.csv` | 用例 × 引擎的通过/失败/耗时 |
| `run_manifest.json` | 版本、哈希、配置快照 |
| `junit.xml` | CI 可读 |
| `report.md` | 人读摘要 |

## 原则

- 报告只陈述事实：通过、失败、跳过、证据来源（`LIVE` / `RECORDED`）标记。
- 不把 `RECORDED` 结果写成 `LIVE` 结果。
- 不修改 ETL 仓库，导出到独立目录。

## 第一周

- D5：SPI + Markdown 骨架。

## DoD

- 一次运行能导出完整报告包。
- 报告字段有 schema 校验。
- 报告可直接用于最终文档。

## 相关

- [Gate](../gate/README.md)
- [契约](../../../../../../../../docs/contracts.md)
