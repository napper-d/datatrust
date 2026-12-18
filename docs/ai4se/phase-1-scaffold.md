# 阶段 1 · 项目骨架与分工落地

- 日期：2026-12-09
- 参与：项目发起人（范围与取舍决策）+ AI 助手（脚手架与文档初稿）
- 阶段目标：把提案与分工方案落成可编译、可启动、可协作的仓库骨架
- 关联 commit：`07659b7`（2026-12-10 `chore: initial scaffold for DataTrust acceptance platform`；本记录写于提交之前，提交后回填哈希）

## 1. 背景与约束

**要解决的问题**

- 设计文档已有，但没有可运行的工程。
- 4 人即将并行开发，需要先固定目录、契约、所有权和协作方式。
- 需要留下符合 Assignment B 要求的 AI4SE 证据。

**范围**

- 目录结构、Maven、Spring Boot、Flyway、SPI v0.1。
- Docker Compose、CI 骨架、前端骨架。
- `docs/` 分工/契约/流程/测试/运行文档。
- 各实现目录 README。

**明确不做**

- 不实现业务逻辑（PG/Neo4j/Hive 执行器、24 项断言、报告、Gate、UI 页面）。
- 不引入 JTA、微服务、RBAC、多租户、AI 功能。
- 不在本阶段生成完整 24 条规则（信息需从上游核对）。

**技术约束**

- Java 21、Spring Boot 3.5、PostgreSQL、Neo4j、ActiveMQ。
- 本地单机；Docker 只用于基础设施。
- 契约先行，W1 D2 发布 v0.1，D5 冻结 v1.0。

## 2. Prompt

以下为摘要，关键句保留：

1. 分工阶段：
   > “考虑 etl 项目中是按照各个数据库做了分工，我希望可以在 java 项目中也采取类似的分工形式，请你新建一个文件来详细描述项目结构以及分工方式。”

2. 脚手架阶段（原文）：
   > “现在在当前文件夹下按照你设计的结构初始化一下项目文件夹，我希望你尽可能将分工细节拆分在项目文件夹的docs目录下及各个实现目录的readme中，另外你可以进行恰当的第一阶段的ai4se信息的记录”

**AI 被要求遵守的约束**：按已有设计，不扩大范围；复用 ETL 契约但不复制代码；文档分层，避免重复。

## 3. AI 产出

| 类别 | 产出 |
|---|---|
| 构建 | `pom.xml`、`backend/pom.xml`、`backend/Dockerfile` |
| 配置 | `application.yml`、`V1__baseline.sql`、`ExecutorProperties` |
| 代码 | `DataTrustApplication`、`ApiInfoController`、`QueueNames`、JMS/OpenAPI 配置、SPI v0.1（9 个文件） |
| 前端 | Vite + React 骨架、API client、页面清单 |
| 基础设施 | `docker-compose.yml`、initdb、`.env.example`、CI |
| 数据包 | `suite.yaml`（17 条）、`rules.yaml`（8 条示例）、`gate.yaml`、3 个 engine 配置、3 个查询目录 README |
| 文档 | 根 README、`docs/` 10 篇（含 3 篇引擎说明）、4 个 ADR、RFC 流程、AI4SE 目录 |
| 模块说明 | 各实现目录、数据包、前端与基础设施 README |

## 4. 人工判断

### 接受

| 产出 | 理由 |
|---|---|
| 按引擎纵向分工 | 与 ETL 心智一致，组员已有领域知识 |
| `QueryExecutor` SPI 形状 | 请求/结果分离，便于 mock 与多引擎 |
| 目录级 owner | 减少并行冲突 |
| 文档分层（docs / README / AI4SE） | 答辩与日常协作都能用 |

### 修改

| 原始方案 | 修改 | 理由 |
|---|---|---|
| R1 同时负责平台、UI、治理 | 拆为 M1 平台、M2 质量、M4 前端 | 避免 M1 过载 |
| 查询平均分配 | 按 `stores` 分配（M2 11 / M3 10 / M4 12） | 以契约为准，减少扯皮 |
| `suite.yaml` 内联 SQL/Cypher | 改为文件引用 `queries/{engine}/` | 避免 YAML 膨胀与合并冲突 |
| M4 第一周做 B09/S01 | 增加 B01/B02，提前验证执行器 | 先打通最小链路 |
| M1 负责所有报告导出 | 质量报告渲染交给 M2 | 负载再平衡 |

> **2026-12-10 调整（本记录之后发生，保留原文以便追溯）**：前端主责由 M4 改为 M1；比较引擎归 M2，异步编排归 M3；B03/B04 按 ETL 契约只做 Hive，因此 M2 为 **11 条**（与最初一致）。三块深度分工见 [`../roadmap.md`](../roadmap.md) 与 [`../roles.md`](../roles.md)。

### 拒绝 / 未采纳

| 方案 | 理由 |
|---|---|
| JTA / XA | 3 周内收益低、调试成本高；见 ADR-0001 |
| 微服务、服务网格 | 与 L4 范围不符 |
| RBAC、多租户、登录 | 本地单机，不做 |
| AI 推荐/总结 | 不是本项目重点，且增加不确定性 |
| 完整元数据目录 | 与血缘重复，范围过大 |
| 在脚手架阶段生成全部 24 条规则 | 需先核对上游 `docs/05` 与 `docs/01`，避免臆造字段 |
| H2 作为元数据库 | 方言漂移风险；见 ADR-0003 |
| 现场强承诺 Hive | 环境不可控；见 ADR-0004 |

### 人工补充（非 AI 决策）

- 项目选题、L4 定位、3 个工程亮点、砍 JTA/RBAC/AI。
- “PG + Neo4j 现场、Hive fixture”的演示策略。
- 4 人分工的引擎所有权原则。

## 5. 验证

| 命令 | 结果 | 说明 |
|---|---|---|
| `mvn -B -f backend/pom.xml -DskipTests package` | ✅ BUILD SUCCESS（52.2s） | 编译 15 个源文件，生成可执行 jar |
| `mvn -B -f backend/pom.xml test` | ✅ BUILD SUCCESS；1 个测试跳过 | Docker 守护进程未启动，Testcontainers 自动跳过 |
| `npm install --no-audit --no-fund` | ✅ added 63 packages | 前端依赖安装成功 |
| `npm ci --no-audit --no-fund` | ✅ added 63 packages（7s） | 验证 lockfile 可用于 CI |
| `npm run build` | ✅ 32 modules，dist 生成 | JS 144.40 kB（gzip 47.00 kB） |
| `docker compose -f docker/docker-compose.yml config --quiet` | ✅ OK | Compose 语法与变量替换通过 |
| `docker info` | ❌ 守护进程未运行 | 因此未验证 Flyway 实库迁移、PG/Neo4j 连接 |

**未验证项（必须补）**

- [x] 启动 Docker Desktop 后跑 `mvn test`，确认 Flyway + Spring 上下文（2026-12-10 由 `spring-boot:run` 实测替代，见下）。
- [x] `docker compose up -d postgres neo4j activemq` 后启动后端，访问 `/actuator/health` 与 `/swagger-ui.html`。
- [x] 确认 `V1__baseline.sql` 在 PostgreSQL 16 上执行成功。

### 2026-12-10 环境实测补充

| 检查 | 结果 | 证据 |
|---|---|---|
| Compose 启动 | ✅ PG / Neo4j healthy，ActiveMQ up | `docker compose ps` |
| Flyway | ✅ `1 - baseline` success，public 下 12 张表（含 `flyway_schema_history`） | `flyway_schema_history` 查询 |
| 健康检查 | ✅ 整体 `UP`：db、jms（ActiveMQ）、neo4j 5.26.35、diskSpace 均 UP | `/actuator/health` |
| API 文档 | ✅ `/api-docs` 200，`/swagger-ui.html` 200 | 浏览器/HTTP |
| 前端 | ✅ `http://localhost:5173` 200，`/api` 代理返回 `DataTrust 0.1.0 UP` | 页面与代理请求 |

**实测中发现并修复的问题**

1. Neo4j 健康检查 503：应用未配置认证，容器启用了 `NEO4J_AUTH`。
   修复：`application.yml` 增加 `spring.neo4j.uri/authentication`，默认与 Compose 对齐；`docker-compose.yml` 的 backend 增加 `DATATRUST_NEO4J_*`；`runbook.md` 与 `docker/README.md` 同步。
2. Compose 的 backend 只依赖 postgres；补充 `neo4j: service_healthy` 与 `activemq: service_started`，避免启动顺序竞态。

## 6. 遗留问题与风险

| 问题 | 影响 | 处理 |
|---|---|---|
| Docker 未运行 | 集成链路未实测 | W1 D1 第一件事 |
| `rules.yaml` 只有 8 条 | 24 项断言不完整 | M2 对照上游补齐 |
| `V1` 表结构是基线 | 与后续 JPA 实体可能不一致 | M1 在 D1 核对；用新迁移修正 |
| 契约未冻结 | 并行开发可能返工 | D2 v0.1 / D5 v1.0 |
| `suite.yaml` 的 implementations 为空 | 运行时会 SKIPPED | 各 owner 按分配填充 |
| 前端只有骨架 | 不能演示业务 | M1 按页面优先级实现（原计划 M4，2026-12-10 调整） |

## 7. 证据路径

- 构建：`backend/pom.xml`、`backend/target/datatrust-backend-0.1.0-SNAPSHOT.jar`
- 迁移：`backend/src/main/resources/db/migration/V1__baseline.sql`
- SPI：`backend/src/main/java/com/example/datatrust/executor/spi/`
- 分工：`docs/roles.md`
- 契约：`docs/contracts.md`
- 决策：`docs/decisions/ADR-0001` ~ `ADR-0004`
- 基础设施：`docker/docker-compose.yml`、`.github/workflows/ci.yml`
- 本记录：`docs/ai4se/phase-1-scaffold.md`

## 8. 下一步

1. 初始化 Git，首次提交建议：
   `chore: scaffold DataTrust project structure and role docs`
2. 组员认领 M1–M4，填写 `docs/ai4se/mN.md` 的第一条记录。
3. W1 D1：启动 Docker，验证迁移与上下文。
4. W1 D2：发布并评审 SPI v0.1。
