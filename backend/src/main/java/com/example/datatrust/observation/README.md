# observation — 性能数据导入与对比

> Owner：**M3**

> 状态（2026-12-17）：已实现 `ObservationService` + `ObservationController`。
> `POST /api/observations/import` 接收 bench `summary.csv` 原文（`Content-Type: text/csv` 或 `text/plain`，
> 可带 `source` / `runId` 查询参数）；`GET /api/compare?runId=&engine=&caseId=` 返回规范化 metrics。
> 不改表结构：列存在 `observation.metrics` JSON（engine、caseId、medianMs、minMs、maxMs、rows、status）。
> 单测 `ObservationServiceTest`（4 个）；Docker 可用后全量测试通过（Spring 上下文含 ObservationController；合并 `main` 后为 207 tests）。
> 未用真实 HTTP 在 PostgreSQL 上端到端跑 import/compare（服务层单测通过）。

## 职责

- 导入 bench 的 `summary.csv` 与历史运行耗时。
- 存储为 `observation`，按 `run + engine + case` 查询。
- 质量-性能联合视图：同一用例在不同引擎上的正确性与耗时。
- 提供 `POST /api/observations/import`、`GET /api/compare`。
- 性能预算断言（`PERFORMANCE_BUDGET`）的数据来源。

## 不做

- 不在平台内重新实现基准 runner（预热、重复、median 由 bench 负责）。
- 不做 Hive 现场性能对比承诺。
- 不做生产级调度。

## 数据来源

| 来源 | 用途 |
|---|---|
| `bench/results/*/summary.csv` | 历史基线 |
| `test_result.elapsed_ms` | 平台自身运行 |
| `data/manifest.json` | 数据版本对齐 |

## 第一周

- D5：导入器骨架 + CSV 解析。

## DoD

- 能导入一份 `summary.csv` 并在 API 查询。
- 趋势图数据可直接给前端。
- 性能结论标注数据来源与版本。

## 相关

- [报告](../report/README.md)
- [测试策略](../../../../../../../../docs/testing.md)
