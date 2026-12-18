# DataTrust 项目结构与分工

> 版本：1.0 · 2026-12-09
> 关联：`DataTrust-项目设计.md`（提案）、`DataTrust-技术设计-详细版.md`（实现细节）
> 原则：**按引擎纵向分工，平台核心横向支撑；每个目录一个 owner；契约先行。**
>
> **仓库内权威版本**：`datatrust/docs/roles.md`（已按实际目录与第一周任务更新）。本文件保留为分工讨论稿。

## 1. 分工原则

1. **按引擎纵向分工**：M2 负责 PostgreSQL，M3 负责 Hive/Spark，M4 负责 Neo4j，镜像 ETL 项目的 R2/R3/R4。
2. **平台核心横向支撑**：M1 负责测试模型、比较、报告、Gate、API、集成，镜像 R1 的统筹角色。
3. **契约先行**：M1 先发布 `QueryExecutor`、`SchemaIntrospector`、`TestSuite`、`QueryResult`、`NormalizationRule` 等接口/schema；引擎 owner 并行开发。
4. **目录所有权**：每个目录只有一个 owner；跨目录修改走 PR。
5. **查询按 `stores` 分配**：以 `bench/catalog/queries.yaml` 的 `tier` 和 `stores` 为准，不按个人喜好分配。

## 2. 角色总览

| 代号 |  主责 |  关键词 |
|---|---|---|
| M1 | 平台核心、比较、报告、Gate、API、集成 | R1 | 契约、编排、证据 |
| M2 | PostgreSQL、24 项断言、问题台账 | R2 | 关系型、质量、闭环 |
| M3 | Hive/Spark、性能、Docker/CI | R3 | 分布式、运维、基准 |
| M4 | Neo4j、血缘、前端 | R4 | 图、影响分析、可视化 |


## 3. 与 ETL 分工的对应

| ETL | Java | 延续什么 | 变化什么 |
|---|---|---|---|
| R1 统筹/参考实现/UI/治理 | M1 平台/集成 | 契约、集成、验收、AI4SE | UI 交给 M4；质量/问题交给 M2；M1 专注平台核心 |
| R2 PostgreSQL | M2 PostgreSQL | 关系型 schema、SQL、质量报告 | 增加 24 项断言和问题台账 |
| R3 Hive/Spark | M3 Hive/Spark | 分布式 schema、查询、性能 | 增加 fixture 回放、Docker/CI |
| R4 Neo4j | M4 Neo4j | 图模型、Cypher、特色查询 | 增加血缘/影响和前端 |

**为什么不是完全照搬 R1–R4**：ETL 项目里 R1 同时做统筹、UI、治理；Java 项目的平台核心更大，所以把 R1 的职责拆成三块：

- 平台/集成 → M1
- 质量/问题 → M2（SQL 密集，和关系型 owner 天然匹配）
- 前端/可视化 → M4（图查询和血缘可视化天然匹配）

按引擎的所有权仍然保持：M2 PG、M3 Hive、M4 Neo4j。

## 4. 项目结构

```text
datatrust/
├─ backend/
│  ├─ src/main/java/com/example/datatrust/
│  │  ├─ catalog/            # M1: model/service；M2/M3/M4: introspector
│  │  ├─ suite/              # M1: TestSuite/QueryCase/TestRun/TestResult
│  │  ├─ executor/
│  │  │  ├─ spi/             # M1: QueryExecutor/SchemaIntrospector
│  │  │  ├─ postgres/        # M2
│  │  │  ├─ hive/            # M3
│  │  │  ├─ neo4j/           # M4
│  │  │  └─ fixture/         # M3
│  │  ├─ compare/            # M1: Normalizer/Comparator/Diff
│  │  ├─ assertion/          # M2: 24 项断言
│  │  ├─ issue/              # M2: 状态机/导出
│  │  ├─ report/             # M1: SPI/generic；M2: quality renderer
│  │  ├─ gate/               # M1
│  │  ├─ lineage/            # M4
│  │  ├─ observation/        # M3: 性能导入/对比
│  │  ├─ web/                # M1: REST/DTO/错误处理
│  │  ├─ config/             # M1: JMS/OpenAPI/Jackson
│  │  └─ common/             # M1: 加密/分页/异常
│  ├─ src/main/resources/
│  │  ├─ db/migration/       # M1: Flyway
│  │  ├─ suites/             # M1: 套件模板
│  │  └─ rules/              # M2: 规则模板
│  └─ src/test/java/         # 各自包内；集成测试按 owner
├─ frontend/                 # M4: React UI
├─ packs/movie-dw/
│  ├─ suite.yaml             # M1
│  ├─ rules.yaml             # M2
│  └─ engines/
│     ├─ postgres.yaml       # M2
│     ├─ hive.yaml           # M3
│     └─ neo4j.yaml          # M4
├─ docker/                   # M3: docker-compose
├─ .github/workflows/        # M3: CI
├─ docs/
│  ├─ architecture.md        # M1
│  ├─ engine-postgres.md     # M2
│  ├─ engine-hive.md         # M3
│  ├─ engine-neo4j.md        # M4
│  └─ ai4se/                 # M1 汇总，全员记录
└─ README.md                 # M1
```

> 类级结构（实体、SPI、控制器）见 `DataTrust-技术设计-详细版.md` 第 10 节。

## 5. 模块所有权矩阵

| 模块 | 主责 | 评审 | 说明 |
|---|---|---|---|
| `catalog` 模型/服务 | M1 | 全员 | 数据源、数据集、schema |
| `catalog` introspector | M2/M3/M4 | M1 | 各引擎自己实现 |
| `suite` | M1 | 全员 | 套件、用例、运行、结果 |
| `executor/spi` | M1 | 全员 | 接口与 DTO |
| `executor/postgres` | M2 | M1 | JDBC + 方言 |
| `executor/hive` | M3 | M1 | JDBC + 方言 |
| `executor/neo4j` | M4 | M1 | Cypher + 图结果 |
| `executor/fixture` | M3 | M1 | 回放 |
| `compare` | M1 | 全员 | 归一化、比较、差异 |
| `assertion` | M2 | M1 | 24 项断言 |
| `issue` | M2 | M1 | 状态机、导出 |
| `report` SPI/generic | M1 | 全员 | 报告接口 |
| `report` quality renderer | M2 | M1 | ETL 兼容格式 |
| `gate` | M1 | 全员 | PASS/WARN/BLOCK |
| `lineage` | M4 | M1 | 血缘/影响 |
| `observation` | M3 | M1 | 性能导入/对比 |
| `web` API | M1 | 全员 | REST/OpenAPI |
| `frontend` | M4 | M1 | React UI |
| `docker` / CI | M3 | M1 | 容器、Actions |
| `docs` / AI4SE | M1 | 全员 | 架构、日志汇总 |

## 6. 查询实现分配

以 `bench/catalog/queries.yaml` 的 `tier` 和 `stores` 为准：

| 查询 | Tier | Stores | M2 PG | M3 Hive | M4 Neo4j |
|---|---|---|---|---|---|
| B01 | core | 三库 | ✓ | ✓ | ✓ |
| B02 | core | 三库 | ✓ | ✓ | ✓ |
| B03 | coverage | distributed | - | ✓ | - |
| B04 | coverage | distributed | - | ✓ | - |
| B05 | core | 三库 | ✓ | ✓ | ✓ |
| B06 | core | 三库 | ✓ | ✓ | ✓ |
| B07 | core | 三库 | ✓ | ✓ | ✓ |
| B08 | core | 三库 | ✓ | ✓ | ✓ |
| B09 | core | 三库 | ✓ | ✓ | ✓ |
| B10 | coverage | graph | - | - | ✓ |
| B11 | core | 三库 | ✓ | ✓ | ✓ |
| B12 | coverage | relational | ✓ | - | - |
| B13 | coverage | relational | ✓ | - | - |
| B14 | coverage | relational | ✓ | - | - |
| S01 | showcase | graph | - | - | ✓ |
| S02 | showcase | graph | - | - | ✓ |
| S03 | showcase | graph | - | - | ✓ |

**工作量**：

- M2：8 条 core + B12–B14 = **11 条**
- M3：8 条 core + B03–B04 = **10 条**
- M4：8 条 core + B10 + S01–S03 = **12 条**

> core 的 8 条三库都要实现，但各引擎的实现由各自 owner 负责；跨引擎比较是 M1 的平台能力，不是某个 owner 的私活。

## 7. 各角色详细职责

### M1 — 平台与集成（R1）

**主责目录**：`suite/`、`compare/`、`report/`（SPI/generic）、`gate/`、`web/`、`config/`、`common/`、`catalog/` 模型。

**核心交付**

- 领域模型：`TestSuite`、`QueryCase`、`TestRun`、`TestResult`、`ExpectedResult`。
- `QueryExecutor` / `SchemaIntrospector` / `ReportRenderer` / `GatePolicy` 接口。
- 运行编排：创建 Run、JMS 投递、状态机、重试、死信。
- 归一化 + 比较 + 差异输出。
- 报告与 Gate；OpenAPI；ETL 产物导入器。
- 集成测试、应用配置、AI4SE 汇总。

**第一周任务**

- D1：仓库骨架、Maven、Spring Boot、Flyway、实体。
- D2：发布 SPI/schema v0.1；mock executor；API 骨架。
- D3–D4：suite 导入、golden 加载、B01 端到端。
- D5：比较器 + 差异；SPI v1.0 冻结。

**Definition of Done**

- B01 在 mock/PG 上端到端通过。
- 报告与 Gate 可导出。
- OpenAPI 可访问。
- 集成测试覆盖核心链路。
- 每周 AI4SE 日志汇总。

---

### M2 — PostgreSQL 与质量（R2）

**主责目录**：`executor/postgres/`、`assertion/`、`issue/`、`report/quality/`、`packs/movie-dw/engines/postgres.yaml`。

**核心交付**

- PG JDBC executor：连接、只读、超时、行数上限、方言。
- PG introspection：表、字段、主键、外键、行数。
- 11 条 PG 查询：B01、B02、B05–B09、B11、B12–B14。
- 24 项断言：PK/FK/空值/值域；复合主键。
- 问题台账：自动建单、状态机、Markdown 导出。
- `quality_report.json` 渲染器（与 ETL 兼容）。
- Testcontainers PG 集成测试。

**第一周任务**

- D1：PG Testcontainers + 连接配置。
- D2：introspection + B01/B02。
- D3–D4：B05–B09。
- D5：24 项断言清单 + 前 6 项实现。

**Definition of Done**

- 11 条查询与 golden 一致。
- 24 项断言可运行、可导出。
- 失败能自动建问题单。
- PG 集成测试通过。

---

### M3 — Hive/Spark 与运维（R3）

**主责目录**：`executor/hive/`、`executor/fixture/`、`observation/`、`docker/`、`.github/workflows/`、`packs/movie-dw/engines/hive.yaml`。

**核心交付**

- Hive/Spark JDBC executor：连接、方言、超时、行数上限。
- Hive introspection：库、表、分区、字段。
- 10 条 Hive 查询：B01、B02、B05–B09、B11、B03–B04。
- `FixtureQueryExecutor`：回放已记录结果，保证 CI/演示不依赖 Hive。
- 性能导入：`summary.csv`、基准结果；质量-性能对比数据。
- Docker Compose：app + PostgreSQL + Neo4j + ActiveMQ；Hive 可选。
- GitHub Actions：build/test/package。
- Hive 集成/契约测试。

**第一周任务**

- D1：Hive JDBC spike（能连就 live，不能连就 fixture）。
- D2：fixture executor + B01/B02。
- D3–D4：B05–B09。
- D5：Docker Compose 骨架 + CI 骨架。

**Definition of Done**

- 10 条查询在 Hive 或 fixture 上可执行、可对比。
- Docker Compose 一条命令起 PG + Neo4j + ActiveMQ。
- CI 绿；性能导入可用。
- Hive 限制写进 `docs/engine-hive.md`。

---

### M4 — Neo4j 与血缘/前端（R4）

**主责目录**：`executor/neo4j/`、`lineage/`、`frontend/`、`packs/movie-dw/engines/neo4j.yaml`。

**核心交付**

- Neo4j Cypher executor：Bolt/HTTP、只读、超时、行数上限。
- 图结果归一化：节点/关系/路径 → 表格。
- 12 条图查询：B01、B02、B05–B09、B11、B10、S01–S03。
- 血缘/影响：节点、边、递归查询/BFS、Mermaid 导出。
- 前端：数据集、套件、运行、差异、报告、问题、血缘页面（M4 主责壳、差异、血缘；其余页面可由 M1/M3 分担）。
- Testcontainers Neo4j 集成测试。

**第一周任务**

- D1：Neo4j Testcontainers + Cypher executor。
- D2：图结果归一化 + B01/B02/B09。
- D3–D4：S01 + UI 骨架 + 差异页原型。
- D5：与 M1 联调 + `docs/engine-neo4j.md` 初稿。

**Definition of Done**

- 12 条查询与 golden 一致。
- 血缘影响分析可演示。
- 前端能完成“运行 → 差异 → 报告 → 问题”的闭环。
- Neo4j 集成测试通过。

## 8. 接口与契约

| 契约 | Owner | 内容 | 冻结 |
|---|---|---|---|
| `QueryExecutor` | M1 | `execute(QueryRequest) → QueryResult` | D2 v0.1 / D5 v1.0 |
| `SchemaIntrospector` | M1 | 表/字段/键/行数 | D2 v0.1 |
| `QueryRequest/QueryResult` | M1 | 参数、列、行、耗时 | D2 v0.1 |
| `TestSuite/QueryCase` | M1 | YAML schema | D3 |
| `NormalizationRule` | M1 | 列映射、类型、NULL、浮点、排序 | D5 |
| `ReportRenderer` | M1 | 报告格式 SPI | D5 |
| `GatePolicy` | M1 | PASS/WARN/BLOCK | D5 |
| API DTO/OpenAPI | M1 | REST 请求/响应/错误 | D5 |
| `Issue` 状态机 | M2 | OPEN→…→CLOSED | D5 |
| `Lineage` schema | M4 | 节点/边/影响 | D7 |

**规则**：契约冻结后，修改需在 `docs/contracts/` 写 RFC，M1 批准，并通知所有 owner。