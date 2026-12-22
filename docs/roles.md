# 分工与所有权

> Owner：M1 ｜ 更新：2026-12-17 ｜ 状态：M3 已认领（M1/M2/M4 待认领）
> 路线图：[roadmap.md](roadmap.md) ｜ 任务卡：[tasks/](tasks/) ｜ 讨论稿：`../../DataTrust-项目结构与分工.md`
> **本文为仓库内权威版本。**

## 1. 原则

1. **一人一个深度块**：M2 比较引擎、M3 异步编排、M4 血缘影响；每人有可讲的技术点。
2. **M1 做组装层**：契约、元数据、导入、断言配置、问题台账、Gate、报告、API、前端、文档。
3. **按引擎纵向分工**：M2 = PostgreSQL，M3 = Hive/Spark，M4 = Neo4j，镜像 ETL 的 R2/R3/R4。
4. **契约先行**：M1 在 D2 发布 SPI v0.1，D5 冻结 v1.0；三人并行开发。
5. **目录唯一 owner**；前端页面另设 reviewer，不设第二 owner。
6. **查询按 `stores` 分配**：以 `packs/movie-dw/suite.yaml` 的 `tier` / `implementations` 为准。

## 2. 角色总览

| 代号 | 姓名 | 主责 | 深度块 | ETL 对应 |
|---|---|---|---|---|
| M1 | 待认领 | 平台组装、API、前端、文档 | 无（薄而宽的组装层） | R1 |
| M2 | 待认领 | PostgreSQL、一致性比较、24 项规则 | **比较引擎** | R2 |
| M3 | 董泽福 | Hive/Spark、Docker/CI | **异步编排（JMS）** | R3 |
| M4 | Scilana | Neo4j、血缘 | **影响分析** | R4 |

> 认领后把姓名填进上表，并在 `docs/ai4se/mN.md` 写下自己的第一条记录。

## 3. 与 ETL 分工的对应

| ETL | Java | 延续 | 变化 |
|---|---|---|---|
| R1 统筹/参考实现/UI/治理 | M1 平台/API/前端 | 契约、集成、验收、UI、AI4SE | 比较→M2；编排→M3；血缘→M4 |
| R2 PostgreSQL | M2 PostgreSQL | 关系型 schema、SQL、质量 | 增加**比较引擎** |
| R3 Hive/Spark | M3 Hive/Spark | 分布式 schema、查询、性能 | 增加**JMS 编排**、Docker/CI |
| R4 Neo4j | M4 Neo4j | 图模型、Cypher、特色查询 | 增加**影响分析** |

**与上一版的变化**：前端从 M4 回到 M1。R1 在 ETL 里本来就负责 UI 与治理，这是回归而非新增；同时把“比较”和“编排”从 M1 拆出，避免 M1 既做深度又做组装。

## 4. 模块所有权矩阵

| 模块 | 主责 | 评审 | 说明 |
|---|---|---|---|
| `catalog` 模型/服务 | M1 | 全员 | 引擎、数据集、schema |
| `catalog` introspector | M2/M3/M4 | M1 | 各引擎自己实现 |
| `suite` 模型/导入 | M1 | 全员 | 套件、用例、结果 |
| `suite` 编排 | **M3** | M1 | 提交、状态机、重试、死信 |
| `executor/spi` | M1 | 全员 | 接口与 DTO |
| `executor/jdbc` | M1 | M2 | 通用 JDBC 执行器与连接池（`type: JDBC`；PG 只读事务与超时） |
| `executor/hive` | M3 | M1 | JDBC + 方言 |
| `executor/neo4j` | M4 | M1 | Cypher + 图结果 |
| `executor/fixture` | M3 | M1 | 回放 |
| `compare` | **M2** | M1 | 归一化、比较、差异 |
| `assertion` 执行器 | M1 | M2 | 规则加载、求值、结果落库 |
| `rules.yaml` 24 项规则 | **M2** | M1 | 字段名与阈值以 ETL `docs/05`、`docs/01` 为准 |
| `issue` | M1 | M2 | 状态机、导出 |
| `report` SPI/generic | M1 | 全员 | 报告接口 |
| `report` quality renderer | M1 | M2 | ETL 兼容格式 |
| `gate` | M1 | 全员 | PASS/WARN/BLOCK |
| `lineage` | **M4** | M1 | 血缘/影响 |
| `observation` | M3 | M1 | 性能导入/对比 |
| `web` API | M1 | 全员 | REST/OpenAPI |
| `frontend` | **M1** | M2/M3/M4 | React UI（页面 reviewer 制） |
| `docker` / CI | M3 | M1 | 容器、Actions |
| `docs` / AI4SE | M1 | 全员 | 架构、日志汇总 |

## 5. 查询实现分配（33 条）

| 查询 | Tier | Stores | M2 PG | M3 Hive | M4 Neo4j |
|---|---|---|---|---|---|
| B01 | core | 三库 | ✓ | ✓ | ✓ |
| B02 | core | 三库 | ✓ | ✓ | ✓ |
| B03 | coverage | Hive | - | ✓ | - |
| B04 | coverage | Hive | - | ✓ | - |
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

**工作量**

- M2：8 条 core + B12–B14 = **11 条**
- M3：8 条 core + B03/B04 = **10 条**
- M4：8 条 core + B10 + S01–S03 = **12 条**
- 合计 **33 条**

> core 的 8 条三库都要实现，但各引擎由各自 owner 负责；跨引擎比较是 M2 的比较引擎，不是某个 owner 的私活。

## 6. 各角色职责

### M1 — 平台组装、API、前端

> 任务卡：[tasks/m1.md](tasks/m1.md)（含已完成 / 剩余 / 明确不做三段）

**主责目录**：`suite/`（模型与导入）、`assertion/`、`issue/`、`gate/`、`report/`、`web/`、`config/`、`common/`、`catalog/` 模型、`frontend/`、`docs/`。

**核心交付**

- V1–V5 迁移、14 张表的实体与仓储。
- 套件导入（`suite.yaml` + 查询文件 + golden）。
- 契约包就绪检查（`GET /api/packs` + 界面面板）。
- 断言通用执行器与规则加载（24 条规则由 M2 提供）；问题台账状态机。
- Gate 100% 口径求值；报告 SPI 与渲染。
- REST API、DTO、错误模型、OpenAPI。
- 前端 6 页接线（概览/运行/差异/证据/发现/覆盖）。
- 文档、AI4SE 汇总、集成与彩排。

**明确不做**：比较算法（M2）、异步编排（M3）、血缘后端（M4）、三个引擎适配器。

**DoD**

- B01 端到端跑通（导入 → 触发 → 执行 → 落库 → 差异）。
- 6 页无 mock；`/api-docs` 可完成主流程。
- Gate 结论与证据页一致。

---

### M2 — PostgreSQL 与一致性比较

**主责目录**：`compare/`、`packs/movie-dw/queries/postgres/`、`packs/movie-dw/rules.yaml`、`docs/compare.md`、`docs/engine-postgres.md`（P0 后 PostgreSQL 由 M1 的通用 `executor/jdbc/` 执行，M2 评审连接/只读语义）。

**深度块：比较引擎**

- `Normalizer`：NULL / NaN / `-0.0` / 浮点 / 时间 / 精度。
- `RowHasher`：canonical row hash，含列顺序。
- `ComparisonEngineImpl`：多重集比较、对 golden、跨引擎。
- `Diff`：missing / extra / mismatched，可定位到行列。
- ≥ 25 个单测，覆盖 8 类边界；1 万行 < 1 秒。

**其余交付**

- PG 执行器：只读、超时、行数上限、方言。
- PG introspection。
- 11 条 PG 查询。
- `rules.yaml` 24 项数据质量规则（字段名以 ETL `docs/05`、`docs/01` 为准）。
- Testcontainers PG 集成测试。

**DoD**

- 比较引擎单测全绿，8 类边界齐全。
- 11 条查询与 golden 一致。
- 差异 JSON 与前端差异页字段对齐。

---

### M3 — Hive/Spark 与异步编排

**主责目录**：`suite/RunOrchestrator*`、`executor/hive/`、`executor/fixture/`、`observation/`、`docker/`、`.github/workflows/`、`packs/movie-dw/queries/hive/`、`docs/orchestration.md`、`docs/engine-hive.md`。

**深度块：JMS 异步编排**

- `RunOrchestrator`：提交、取消、进度。
- 状态机：`PENDING → RUNNING → SUCCESS / FAILED / CANCELLED`。
- 幂等：同一 runId 只执行一次。
- 部分失败：单条 `ERROR` 不拖垮整体。
- 重试 2 次后进 DLQ。
- 执行器查找复用 `CaseRunner` 内部按 `QueryExecutor.engineType()` 建立的路由表，不另建 `ExecutorRegistry`。

**其余交付**

- Hive 执行器 + introspection。
- `FixtureQueryExecutor`：回放 `fixtures/recorded/` 的 JSON，CI/演示不依赖 Hive 在线。
- 10 条 Hive 查询 + `recorded/` 回放数据。
- 性能导入；Docker Compose；CI（含前端 `npm ci` + build）。

**DoD**

- 5 个编排问题都有测试。
- 10 条查询在 Hive live 或 `recorded/` 回放上可执行。
- 一条命令起 PG + Neo4j + ActiveMQ；CI 绿。

---

### M4 — Neo4j 与影响分析

**主责目录**：`lineage/`、`executor/neo4j/`、`packs/movie-dw/queries/neo4j/`、`docs/lineage.md`、`docs/engine-neo4j.md`。

**深度块：血缘与影响分析**

- 节点：`contract / impl / run / diff / finding / gate / table`。
- 边：`COVERS / EXECUTES / PRODUCES / RAISES / BLOCKS`。
- 覆盖矩阵：17 条契约 × 3 引擎。
- 影响分析：下游 BFS、环处理、深度限制。
- Mermaid 导出。

**其余交付**

- Neo4j 执行器 + introspection。
- 图结果归一化：节点/关系/路径 → 稳定表格。
- 12 条 Cypher。
- Testcontainers Neo4j 集成测试。
- 覆盖页领域 reviewer（数据口径，不改样式）。

**DoD**

- B05 能返回 3 实现 + 2 发现 + Gate。
- 改 `table:product` 能查出受影响的用例。
- 有环图不死循环；Mermaid 可渲染。
- 12 条查询与 golden 一致。

## 7. 前端协作（owner + reviewer）

**代码 owner 只有 M1**。reviewer 只审数据形状与业务口径，不改样式。

| 页面 | 代码 owner | 领域 reviewer |
|---|---|---|
| 概览 | M1 | — |
| 运行 | M1 | M3（编排、引擎状态） |
| 差异 | M1 | M2（比较规则） |
| 证据 | M1 | M1（断言、Gate） |
| 发现 | M1 | M1（问题状态机） |
| 覆盖 | M1 | **M4**（血缘数据） |

## 8. 协作与交接

- **契约冻结**：D2 v0.1、D5 v1.0；修改走 `docs/rfcs/` 的 RFC。
- **分支**：`main` 保护；`feat/m1-assembly`、`feat/m2-compare`、`feat/m3-orchestration`、`feat/m4-lineage`。
- **PR**：至少 1 人评审；跨模块改动需 M1 评审。
- **同步**：每日 15 分钟站会；每周 2 次集成 + 1 次演示彩排。
- **DoD**：代码 + 测试 + 文档 + AI4SE 日志 + PR 评审。
- **目录发布**：M1 完成 `roadmap.md` 第 6 节清单后，三人才开始并行。

## 9. 3 周排期

| 周 | M1 | M2 | M3 | M4 |
|---|---|---|---|---|
| W1 | 迁移、实体、导入、契约 v1.0、发布目录 | 比较引擎 + 8 类边界单测 | 状态机 + 幂等 + 重试 | 节点/边模型 + BFS |
| W2 | 断言、问题、Gate、报告、API、前端 3 页 | PG 适配器 + 11 条查询 + 24 项规则 + 跨引擎联调 | Hive/Spark + 10 条查询 + CI | Neo4j + 图归一化 + 12 条 Cypher |
| W3 | 前端剩余 3 页 + 集成 + AI4SE 汇总 | 差异页联调 + 测试/文档 | Docker/CI 收尾 + 测试/文档 | 覆盖页联调 + 测试/文档 |

> 全员 W3 共同：彩排、报告、slides、提交包。

## 10. 集成检查点

| 时间 | 检查点 | 通过标准 |
|---|---|---|
| 12-12 | 目录发布 | 三人拿到任务卡；`mvn test` 绿；能独立提 PR |
| W1 末 | 三个深度块第一版 | 比较单测绿；编排能跑 Fake；血缘能出 B05 图 |
| W2 中点 | 真实链路 | B01 在 PG 端到端；前端 3 页接真实 API |
| W2 末 | 全量 | 17 条用例、33 个实现可跑；断言/问题/Gate 可用 |
| W3 末 | 彩排 | 6 页无 mock；报告可导出；PDF/slides 完成 |

## 11. 负载平衡

| 风险 | 信号 | 对策 |
|---|---|---|
| M1 过载 | 前端接线超 2 人日/周 | 报告渲染交 M2；运行页交 M3；断言规则已归 M2 |
| M2 过载 | 11 条查询 + 比较引擎 | 报告渲染交 M1；S02/S03 可延后（比较引擎仍归 M2） |
| M3 较轻 | 编排提前完成 | 接前端 CI、Docker 收尾、1 个页面 reviewer |
| M4 过载 | 12 条 Cypher + 血缘 | S01–S03 降级为 `recorded/` 回放；血缘先出矩阵再出图 |
| Hive 环境 | 容器启动慢/资源不足 | 单机 Spark 3.5.1 已验证（`--profile hive`）；离线回放 `recorded/`；不搭集群 |
| 比较规则争议 | 三引擎结果对不上 | M2 定规则；每周评审；差异写进报告 |
| 集成延迟 | 各自分支跑不通 | `FakeQueryExecutor` + 每日合并；W1 必须 B01 E2E |

**再平衡原则**：W1 检查点后，按实际进度调整“可移动任务”（页面、文档、测试、Docker/CI），但**深度块归属不变**。

## 12. 评分贡献

| 角色 | 功能 20% | 架构 20% | 亮点 15% | AI4SE 15% | 展示 10% |
|---|---|---|---|---|---|
| M1 | 组装闭环、API、前端 | 分层、契约、组装 | **API 文档** | 汇总与决策记录 | 架构与演示主线 |
| M2 | PG、比较引擎 | 归一化与比较 | **全面测试** | 比较规则记录 | 一致性与差异演示 |
| M3 | Hive/Spark、编排 | 异步与可复现 | **JMS** | 编排阶段记录 | 异步与运维演示 |
| M4 | Neo4j、血缘 | 图模型、影响分析 | 图查询与可视化 | 图/血缘阶段记录 | 影响分析演示 |

> 3 个主亮点：**JMS（M3）**、**全面测试（M2）**、**API 文档（M1）**；Docker/CI 是 L5 支撑。
> 其余 20%（创意 5%、协作 5%、源码 5%、文档 5%）由全员共同承担。

## 13. 决策状态

**已定**

- 实现数量：**33**（严格按 ETL 契约，B03/B04 只做 Hive；M2 11 / M3 10 / M4 12）。
- 问题状态机：**4 态**（OPEN / FIXING / CLOSED / ACCEPTED）；`FIXING` 合并定性、修复、待复测。
- golden 来源：从 ETL bench 导入，不重新录制。
- 前端主责：M1；比较引擎：M2；异步编排：M3；血缘：M4。
- Hive 环境：单机 Spark 3.5.1（`--profile hive`），默认 live；离线回放 `fixtures/recorded/`，证据来源标 `RECORDED`。

**待确认**

1. 角色认领：谁做 M1/M2/M3/M4？
2. 节奏：每日站会 + 每周 2 次集成 + 1 次彩排是否可行？
