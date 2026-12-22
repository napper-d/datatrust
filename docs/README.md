# docs — 文档索引

> 原则：**决策进 docs，实现细节进模块 README，过程证据进 ai4se。**
> 上游设计文档在工作区根目录（`../../DataTrust-*.md`），本目录是仓库内的可执行版本。

## 读什么

| 你是 | 先读 | 再读 |
|---|---|---|
| 新加入的组员 | [roles.md](roles.md) 第 2、6 节 | [roadmap.md](roadmap.md)、[architecture.md](architecture.md) |
| 要接自己的模块 | [share.md](share.md) | [contracts.md](contracts.md)、[tasks/](tasks/) |
| 要写代码 | [contracts.md](contracts.md) | 对应模块 README、[tasks/](tasks/) |
| 要跑起来 | [runbook.md](runbook.md) | [docker/README.md](../docker/README.md) |
| 要提 PR | [workflow.md](workflow.md) | [testing.md](testing.md) |
| 要准备答辩 | [architecture.md](architecture.md) | [decisions/](decisions/) + [ai4se/](ai4se/) |

## 文档清单

| 文档 | 内容 | Owner |
|---|---|---|
| [docs/README.md](README.md) | 文档索引 | M1 |
| [docs/extending.md](extending.md) | 扩展指南：新 JDBC 引擎（零 Java）、非 JDBC SPI 引擎、新 pack（`make_golden` + `bootstrap.yaml`） | M1 |
| [architecture.md](architecture.md) | 分层、模块、运行时序、非目标 | M1 |
| [roles.md](roles.md) | 分工、所有权、查询分配、排期、检查点 | M1 |
| [roadmap.md](roadmap.md) | 三个深度块、目录发布前置清单、未决问题 | M1 |
| [kickoff.md](kickoff.md) | 开工说明：现状、首次运行、分支、各自第一件事、节奏 | M1 |
| [share.md](share.md) | 仓库现状、已就绪接口、三个深度块的接入点、已知坑 | M1 |
| [../packs/README.md](../packs/README.md) | 契约包目录结构与新增 pack 的步骤 | M1 |
| [tasks/](tasks/) | M1/M2/M3/M4 任务卡（目标、接口、验收、DoD） | 全员 |
| [contracts.md](contracts.md) | SPI、YAML schema、API、错误模型、冻结流程 | M1 |
| [workflow.md](workflow.md) | 分支、PR、会议、DoD、提交规范 | M1 |
| [testing.md](testing.md) | 测试金字塔、Testcontainers、交叉验证、CI | M2 |
| [compare.md](compare.md) | 一致性判定、匹配算法与差异页字段 | M2 |
| [lineage.md](lineage.md) | 血缘与影响分析：节点/边、覆盖矩阵、证据关联 | M4 |
| [orchestration.md](orchestration.md) | JMS 异步运行编排：时序图、状态机、幂等/重试/取消/进度 | M3 |
| [runbook.md](runbook.md) | 环境、命令、端口、排错 | M3 |
| [test-flow.md](test-flow.md) | 全流程手动验收测试清单（环境、导入、运行、报告导出、问题、API、重启、回归） | M1 |
| [engine-postgres.md](engine-postgres.md) | PG 方言、坑、验证 | M2 |
| [engine-hive.md](engine-hive.md) | Hive 限制、fixture、验证 | M3 |
| [engine-neo4j.md](engine-neo4j.md) | Cypher、图归一化、验证 | M4 |
| [decisions/](decisions/) | ADR：JMS、分工、元数据存储、Hive 策略 | 全员 |
| [rfcs/](rfcs/) | 契约变更流程与模板 | M1 |
| [ai4se/](ai4se/) | 五阶段索引（`stages.md`）、阶段日志、模板、每人记录、设计输入与 commit 存档 | 全员，M1 汇总 |

## 写作约定

- 中文为主，代码/字段/命令用英文。
- 一篇文档只回答一类问题；超过 300 行就拆。
- 决策必须写“为什么不选另一个”，否则不算决策。
- 过期内容直接删，不保留“历史版本”段落（Git 有历史）。
- 每篇文档头部写 Owner 和最后更新日期。

## 上游文档

> 三份设计文档的副本已归档到 [`ai4se/inputs/`](ai4se/inputs/)（源码交付包自带证据）；工作区根目录原稿仍是历史输入，口径以本目录为准。

| 文档 | 用途 |
|---|---|
| `../../DataTrust-项目设计.md` | 提案、范围、减法清单 |
| `../../DataTrust-技术设计-详细版.md` | 实体、算法、API、3 周排期 |
| `../../DataTrust-项目结构与分工.md` | 分工讨论稿（本目录 `roles.md` 为权威版） |
| `../../REUSE.md` | 与 ETL 项目的复用边界（仓库根目录同名文件） |
