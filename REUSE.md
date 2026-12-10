# REUSE — 与 ETL 项目的复用边界

> 目的：答辩时能清楚说明“哪些是复用，哪些是新做”，避免被认定为重复提交。
> 上游项目：`数据存储与管理/final`（三库对比实验）。

## Reused（复用输入，不复制代码）

| 产物 | 用途 | 使用方式 |
|---|---|---|
| `bench/catalog/queries.yaml` | 17 条查询契约 | 导入为 `QueryCase` 元数据 |
| `bench/catalog/golden/*.json` | 标准答案 | 导入为 `ExpectedResult` |
| `bench/catalog/reference/*.sql` | 参考 SQL | 各引擎 owner 改写/验证时参考 |
| `docs/05_数据治理.md` 的 24 项检查 | 质量规则 | 导入为 Rule Pack |
| `data/manifest.json` | 数据版本与权威行数 | 数据集版本基线 |
| `bench/results/*/summary.csv` | 性能基线 | 趋势对比输入 |
| 归一化 / 哈希 / golden 比较概念 | 算法口径 | Java 独立实现并交叉验证 |

## Not reused（Java 侧独立实现）

- 全部 Java 代码、Spring 配置、JPA 实体、REST API、UI。
- 执行调度、JMS 异步、重试与死信。
- 持久化、运行历史、趋势、Gate。
- 24 项断言的规则引擎与问题台账。
- 报告渲染、血缘/影响分析。
- 与 Python bench 的交叉验证脚本。

## Boundary（边界）

1. DataTrust **只读** ETL 仓库的契约与 golden，不修改上游文件。
2. 运行结果导出到 `datatrust/out/`（或配置目录），是否回填 ETL 项目由上游决定。
3. 不复制 ETL 的报告、PPT 或治理文档；DataTrust 产出自己的运行证据。
4. 两份项目可以各自独立运行；DataTrust 不依赖 `bench` 进程。

## Cross-validation（交叉验证）

- 同一 golden、同一查询、同一引擎，Python bench 与 Java executor 各跑一次。
- 哈希一致 → 增强信心；不一致 → 记录差异、定位原因，差异本身作为治理证据。
- 交叉验证结果写入 `docs/testing.md` 对应章节与最终报告。
