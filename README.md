# DataTrust

> 跨引擎查询一致性与数据可靠性测试平台
> CST3492 Assignment B · 2026-12-30 答辩

DataTrust 把 ETL 项目里的 `bench` 从“脚本 + 文件”升级为“服务 + 数据库 + UI + 工作流”：
导入查询契约，异步执行，归一化比较，定位差异，产出报告、问题单、血缘与 Gate 结论。

**它不是 bench 2.0，也不替代 ETL 项目。** 两者复用数据、契约与 golden，互相交叉验证。

---

## 快速开始

### 1. 启动基础设施

```bash
docker compose -f docker/docker-compose.yml up -d postgres neo4j activemq
```

| 服务 | 地址 | 凭据 |
|---|---|---|
| PostgreSQL（元数据 + `movie_dw`） | `localhost:5432` | `datatrust` / `datatrust` |
| Neo4j | `http://localhost:7474` | `neo4j` / `datatrust123` |
| ActiveMQ 控制台 | `http://localhost:8161` | `admin` / `admin` |

### 2. 启动后端

```bash
mvn -f backend/pom.xml spring-boot:run
```

- API：<http://localhost:8080/api>
- Swagger UI：<http://localhost:8080/swagger-ui.html>
- 健康检查：<http://localhost:8080/actuator/health>

### 3. 启动前端

```bash
cd frontend
npm install
npm run dev
```

前端默认 <http://localhost:5173>，通过 Vite 代理访问 `/api`。

---

## 目录结构

```text
datatrust/
├─ backend/                  Spring Boot 应用
│  └─ src/main/java/com/example/datatrust/
│     ├─ catalog/            数据源、数据集、schema
│     ├─ suite/              套件、用例、运行、结果
│     ├─ executor/           查询执行 SPI 与各引擎适配
│     │  ├─ spi/             接口与 DTO（M1）
│     │  ├─ postgres/        M2
│     │  ├─ hive/            M3
│     │  ├─ neo4j/           M4
│     │  └─ fixture/         M3
│     ├─ compare/            归一化、比较、差异
│     ├─ assertion/          24 项数据断言
│     ├─ issue/              问题台账与状态机
│     ├─ report/             报告渲染与导出
│     ├─ gate/               PASS / WARN / BLOCK
│     ├─ lineage/            血缘与影响分析
│     ├─ observation/        性能数据导入与对比
│     ├─ web/                REST 控制器与 DTO
│     ├─ config/             JMS、OpenAPI、Jackson
│     └─ common/             通用类型与工具
├─ frontend/                 React + Vite UI
├─ packs/movie-dw/           数据集包：套件、规则、引擎、查询、golden、fixture
├─ docker/                   Compose 与初始化脚本
├─ docs/                     架构、分工、契约、流程、AI4SE
└─ .github/workflows/        CI
```

每个实现目录下都有 `README.md`，写明 **owner、职责、契约、DoD、第一周任务**。

---

## 团队分工

| 代号 | 主责 | ETL 对应 |
|---|---|---|
| M1 | 平台组装、API、前端、文档 | R1 |
| M2 | PostgreSQL、一致性比较引擎 | R2 |
| M3 | Hive/Spark、JMS 编排、Docker/CI | R3 |
| M4 | Neo4j、血缘与影响分析 | R4 |

- 完整职责与查询分配：[`docs/roles.md`](docs/roles.md)
- 接口与数据格式：[`docs/contracts.md`](docs/contracts.md)
- 协作流程与 DoD：[`docs/workflow.md`](docs/workflow.md)
- 本地运行与排错：[`docs/runbook.md`](docs/runbook.md)
- AI4SE 记录：[`docs/ai4se/README.md`](docs/ai4se/README.md)

---

## 文档地图

| 文档 | 内容 |
|---|---|
| [`docs/architecture.md`](docs/architecture.md) | 分层、模块、运行时序、非目标 |
| [`docs/roles.md`](docs/roles.md) | 4 人分工、所有权矩阵、查询分配、检查点 |
| [`docs/contracts.md`](docs/contracts.md) | SPI、`suite.yaml`、`rules.yaml`、`engine.yaml`、错误模型 |
| [`docs/workflow.md`](docs/workflow.md) | 分支、PR、会议、DoD、提交规范 |
| [`docs/share.md`](docs/share.md) | 仓库现状、已就绪接口、接入点、已知坑 |
| [`docs/testing.md`](docs/testing.md) | 测试金字塔、Testcontainers、交叉验证、CI 门禁 |
| [`docs/runbook.md`](docs/runbook.md) | 环境、命令、端口、常见故障 |
| [`docs/decisions/`](docs/decisions/) | ADR：JMS 而非 JTA、按引擎分工、元数据存储 |
| [`docs/ai4se/`](docs/ai4se/) | 阶段日志、模板、每人记录 |

上游设计文档（工作区根目录）：

- `../DataTrust-项目设计.md`：提案与范围
- `../DataTrust-技术设计-详细版.md`：实体、算法、API、排期
- `../DataTrust-项目结构与分工.md`：分工讨论稿

---

## 当前状态

- [x] 目录骨架、Maven、Spring Boot、Flyway
- [x] `QueryExecutor` SPI + 三个深度块端口（`ComparisonEngine` / `RunOrchestrator` / `LineageService`）
- [x] Flyway V1–V4（基线 / 验收模型 / 4 态问题 / 证据来源）；14 个实体 + Repository
- [x] Docker Compose（PostgreSQL / Neo4j / ActiveMQ；`--profile hive` 追加单机 Spark 3.5.1，已验证）
- [x] CI 骨架；`mvn test`、`npm run build`、compose config 本地通过
- [x] 17 条契约 / 33 个实现声明；19 个真实 golden
- [x] 分工、契约 v1.0、流程、任务卡、开工说明、AI4SE 文档
- [ ] `movie_dw` 导入脚本 + PG executor + B01 端到端（M2，W1）
- [ ] 比较引擎实现 + 25 个单测（M2，W1）
- [ ] JMS 编排 + `recorded/` 回放执行器（M3，W1）
- [ ] Neo4j 血缘与影响分析（M4，W1）
- [ ] 24 项断言、问题台账、Gate、报告、UI 接真实 API（W2–W3）

范围与“明确不做”清单见 `../DataTrust-项目设计.md`。
