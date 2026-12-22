# 架构

> Owner：M1 ｜ 更新：2026-12-22 ｜ 状态：v1.0（P0 可扩展性改造后同步）

## 1. 目标与非目标

**目标**

- 把查询契约、golden、质量规则变成可重复执行的运行记录。
- 跨引擎比较结果，定位差异，产出可追溯的证据。
- 用 JMS 解耦“触发”与“执行”，用 Gate 把证据变成结论。

**非目标**

- 不做通用 BI、不做数据清洗平台、不做生产级调度。
- 不做 RBAC、多租户、登录体系（本地单机）。
- 不做任意 SQL 编辑器、完整元数据目录、复杂图可视化。
- 不替代 ETL 项目，不复制其代码。

## 2. 上下文

```text
        ┌──────────────────────────────┐
        │        React UI (M1)         │
        └──────────────┬───────────────┘
                       │ REST / JSON
        ┌──────────────▼───────────────┐
        │      Spring Boot (M1)        │
        │  catalog / suite / executor  │
        │  compare / assertion / report│
        │  issue / lineage / gate      │
        └───┬───────────┬──────────┬───┘
            │           │          │
      PostgreSQL     Neo4j      Hive / Spark
      (M2, live)    (M4, live)   (M3, live 优先)
            │
      PostgreSQL metadata + ActiveMQ
```

## 3. 分层

| 层 | 包 | 职责 | 允许依赖 |
|---|---|---|---|
| 接口层 | `web` | REST、DTO、错误映射、OpenAPI | 应用层 |
| 应用层 | `suite`、`report`、`gate`、`issue` | 用例编排、事务边界 | 领域层、基础设施 |
| 领域层 | `catalog`、`compare`、`assertion`、`lineage` | 纯业务规则 | 只依赖 `common` |
| 基础设施 | `executor`、`config`、`common` | 数据库、JMS、外部引擎 | 无业务依赖 |

规则：`web` 不写业务；`compare` 不碰数据库；`executor` 不做比较。

## 4. 模块与 Owner

| 模块 | 职责 | Owner |
|---|---|---|
| `catalog` | 引擎、数据集、结构快照 | M1（模型）/ M2·M3·M4（introspector） |
| `suite` | 套件、用例、运行、结果；单条执行（Planner / Runner / Recorder） | M1（模型/导入/执行装配）/ M3（编排） |
| `executor` | 查询执行 SPI 与适配：`spi`（M1）、通用 `jdbc`（M1，`type: JDBC`）、`hive`/`fixture`（M3）、`neo4j`（M4） | M1（SPI + JDBC）/ M3 / M4 |
| `bootstrap` | 页面一键装载：解析 `bootstrap.yaml`、异步执行 `run_bootstrap.py`、原生目录对话框 | M1 |
| `compare` | 归一化、哈希、比较、差异 | M2 |
| `assertion` | 断言执行器；规则见 `rules.yaml` | M1（执行器）/ M2（24 项规则） |
| `issue` | 问题台账与状态机 | M1 |
| `report` | 报告渲染与导出 | M1 / M2 |
| `gate` | PASS / WARN / BLOCK | M1 |
| `lineage` | 血缘与影响分析 | M4 |
| `observation` | 性能数据导入与对比 | M3 |
| `web` / `config` / `common` | 接口、配置、通用类型 | M1 |

**可扩展性（P0）**：引擎类型/语言是字符串（`engine_profile.type` / `language`），`CaseRunner` 按
`QueryExecutor.engineType()` 自动路由；任意 JDBC 数据库只写 `engines/<name>.yaml`（`type: JDBC`），
非 JDBC 引擎写一个 `QueryExecutor` 实现类。契约与数据装载都在 pack 内（`suite.yaml` 的 `tables`、
`rules.yaml`、`gate.yaml`、`bootstrap.yaml`），表结构由 `packs/<id>/bootstrap/` 提供；扩展步骤见
[`extending.md`](extending.md)。

## 5. 运行时序

```text
POST /api/runs
  → 校验套件与引擎
  → 创建 TestRun(PENDING)，提交事务
  → 事务提交后 JmsTemplate.send(RUN_QUEUE, {runId})
  → @JmsListener 置 RUNNING
  → for case × engine:
        executor.execute(QueryRequest)
        写 TestResult（原始结果摘要 + 耗时）
  → compare(normalize(actual), golden) → diff
  → assertion.evaluate() → AssertionResult
  → issue.autoCreate()（失败项）
  → report.render() / lineage.attach()
  → gate.evaluate() → PASS / WARN / BLOCK
  → TestRun(SUCCESS / FAILED)
  → UI 轮询或 SSE 展示
```

关键约束：

- **幂等**：`runId` 唯一；重复消息直接忽略。
- **append-only**：结果只追加，不覆盖历史。
- **失败隔离**：单条用例失败不终止整个运行。
- **可重试**：执行异常重试 N 次后进 DLQ，并记录原因。

## 6. 数据存储

| 存储 | 内容 | 备注 |
|---|---|---|
| PostgreSQL `datatrust` | 元数据、运行、结果、问题、血缘 | Flyway 管理 |
| PostgreSQL `movie_dw_sample` | 查询目标（关系型；验收用抽样库，全量 `movie_dw` 只展示） | 只读 |
| Neo4j | 查询目标（图） | 只读 |
| Hive / Spark（单机） | 查询目标（Hive 方言） | live 优先，`--profile hive` |
| ActiveMQ | 运行消息 | 本地内嵌或容器 |

表清单见 [`backend/src/main/resources/db/migration/V1__baseline.sql`](../backend/src/main/resources/db/migration/V1__baseline.sql)。

## 7. 质量属性

| 属性 | 做法 |
|---|---|
| 可复现 | 数据版本、查询版本、引擎配置写入 `run_manifest` |
| 可追溯 | 结果 append-only；问题单关联 run/result |
| 安全 | 目标库只读、参数绑定、密码只写 `${ENV:default}` 占位符（数据库只存占位符原文，运行时解析，不落库）、超时与行数上限 |
| 可观测 | Actuator、Micrometer、运行耗时、DLQ |
| 可测试 | Testcontainers、fixture、mock executor |

## 8. 关键决策

- [ADR-0001：JMS 而非 JTA](decisions/ADR-0001-jms-over-jta.md)
- [ADR-0002：按引擎纵向分工](decisions/ADR-0002-engine-ownership.md)
- [ADR-0003：PostgreSQL 作为元数据存储](decisions/ADR-0003-metadata-store.md)

## 9. 部署

```text
本地开发：docker compose（PG + Neo4j + ActiveMQ）+ mvn spring-boot:run + vite dev
CI：GitHub Actions，mvn verify + npm build + compose config
演示：docker compose --profile full（可选），或本地进程
```

不引入 Kubernetes、服务网格、消息集群。
