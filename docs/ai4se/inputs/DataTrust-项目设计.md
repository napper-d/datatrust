# DataTrust — 跨引擎查询一致性与数据可靠性测试平台

## 0. 十秒决策

| 问题 | 回答 |
|---|---|
| 做什么 | 一个本地单机 Web 应用：把 ETL 项目的查询契约、各引擎实现和 golden 变成可重复执行的测试套件，自动发现数据/结果/性能问题，并生成治理证据 |
| 为什么值得 | 有真实用户（我们自己的 ETL 项目）、有现成契约和 golden、能直接反哺数仓报告；技术栈覆盖课程要求 |
| 最大风险 | Hive 环境重、三引擎结果归一化麻烦、范围容易膨胀 |
| 要拍板 | 是否接受“PG + Neo4j 现场、Hive fixture”的演示策略；是否接受砍掉 JTA/RBAC/AI |


## 1. 一句话

DataTrust 是 **bench 的产品化**：把“脚本 + 文件”的基准工具，升级成“服务 + 数据库 + UI + 工作流”的系统记录与自动化层。

它不替代 ETL 项目，也不复制它的代码；它消费 ETL 项目的契约，独立执行、比较、出证据。

## 2. 要解决的问题

ETL 项目已经有三库、17 条查询、golden 和 `bench/`。但现在：

- 跑一次基准要手工敲命令，结果是散落的 JSON/CSV；
- 没有历史、没有趋势，换版本/换人很难复现“上次为什么通过”；
- 失败只是 `false`，没有差异、没有责任人、没有闭环；
- 治理报告靠手工整理，`governance/` 还是空模板。

DataTrust 把这条链路变成：

```text
导入契约 → 异步执行 → 归一化比较 → 差异定位 → 报告/问题/血缘 → Gate
```

## 3. 不是 bench 2.0

| | bench（已有） | DataTrust（增量） |
|---|---|---|
| 形态 | 脚本 + 文件 | 服务 + 数据库 + UI |
| 执行 | 子进程 adapter | 进程内 JDBC/Cypher + 连接池 |
| 结果 | JSON/CSV | 持久化、可查询、可趋势 |
| 比较 | golden | golden + 跨引擎 + 跨版本 |
| 失败 | `false` | 差异样例 + 问题单 + 责任人 |
| 治理 | 手工整理 | 自动导出 `quality_report.json` 等 |
| 发布 | 无 | Gate + CI 退出码 |

**定位**：bench 是协议和参考实现；DataTrust 是系统记录和自动化层。两者交叉验证，不互相替代。

> 答辩口径：讲平台工程（持久化、异步、比较、证据、Gate），不要讲成“bench 的 Java 版”。

## 4. 复杂度：定在 L4

| 层级 | 内容 | 本项目 |
|---|---|---|
| L1 CRUD | 数据源、数据集、用例的增删改查 | 基础 |
| L2 引擎 | 规则求值、SQL/Cypher 执行、归一化 | 做 |
| L3 流水线 | 异步、重试、死信、幂等 | 做 |
| **L4 证据** | **报告、差异、血缘、Gate、审计** | **主目标** |
| L5 工程 | Docker、CI、可观测性、全面测试 | 轻触，不展开 |

## 5. 功能范围

**必须做（MVP）**

- 数据源：PostgreSQL + Neo4j（Hive 用适配器 + fixture）
- 查询契约：导入 ETL 的 17 条查询（B01–B14、S01–S03）
- 测试模型：`TestSuite` / `TestCase` / `TestRun` / `TestResult`
- 执行：SQL/Cypher 两种 `QueryExecutor`，超时、行数上限、只读
- 比较：归一化 + golden + 跨引擎 + 跨版本
- 数据断言：24 项（PK/FK/空值/值域），Rule Pack 配置
- 异步：JMS 队列、重试、死信
- 报告：`quality_report.json`、`comparison_summary.csv`、`junit.xml`
- 问题台账：失败自动建单、状态流转、Markdown 导出
- 血缘：查询→结果→报告的影响分析
- Gate：PASS/WARN/BLOCK + CLI 退出码
- UI：数据集、套件、运行、差异、报告、问题、血缘
- API 文档：Springdoc
- 测试：单元 + 集成 + 契约 + E2E
- 本地启动：`docker compose up` 或 `mvn spring-boot:run`

**应该做（有余力）**

- 跨版本趋势图
- 简单调度（`@Scheduled`）
- Mermaid 血缘图

## 6. 三个工程亮点

| 亮点 | 落点 | 演示证据 |
|---|---|---|
| **JMS 事件驱动** | 测试任务队列、重试、死信、运行状态 | 队列深度、失败重试、DLQ |
| **全面测试** | evaluator 单测、Testcontainers 集成、契约测试、E2E、与 bench 交叉验证 | 覆盖率、测试清单、交叉验证结果 |
| **API 文档** | Springdoc + OpenAPI，覆盖全部端点、请求/响应、错误 schema | Swagger UI、导出的 OpenAPI |


- Docker Compose：app + PostgreSQL + Neo4j + ActiveMQ


## 7. 架构一页

```text
React UI
   ↓ REST
Spring Boot
├─ catalog      数据源/数据集/查询契约
├─ suite        TestSuite/TestCase/TestRun
├─ executor     QueryExecutor (JDBC / Cypher / Fixture)
├─ compare      Normalizer + Comparator + Diff
├─ assert       Rule Pack (24 checks)
├─ report       Renderer + Gate + Export
├─ issue        问题台账/状态机
├─ lineage      血缘/影响
└─ common       JMS, config, error
   ↓
H2/PostgreSQL (metadata)   PostgreSQL / Neo4j / Hive (targets)
```

