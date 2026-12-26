# DataTrust

> 跨引擎查询一致性与数据可靠性测试平台
> CST3492 Assignment B · 2026-12-30 答辩

DataTrust 把 ETL 项目里的 `bench` 从“脚本 + 文件”升级为“服务 + 数据库 + UI + 工作流”：
导入查询契约，异步执行，归一化比较，定位差异，产出报告、问题单、血缘与 Gate 结论。

**它不是 bench 2.0，也不替代 ETL 项目。** 两者复用数据、契约与 golden，互相交叉验证。

---

## 快速开始

### 1. 启动基础设施并装载抽样数据

验收需要三套**同源抽样数据**（`20261202-sample`），它们不在 Git 里。一条命令（需要 Docker Desktop、Python 3 和 ETL 仓库检出）：

```powershell
powershell -ExecutionPolicy Bypass -File scripts/bootstrap_demo.ps1 `
  -EtlRepo 'D:\path\to\amazon-movie-warehouse'
```

`bootstrap_demo.ps1` 会启动 `postgres` / `neo4j` / `activemq`，装载 `movie_dw_sample`、Neo4j 抽样图和单机 Spark 的 `movie_dw` 抽样表（`--profile hive`）。它只是 `docker compose up` + `scripts/bootstrap_pack.ps1 -Pack movie-dw` 的封装；装载步骤写在 [`packs/movie-dw/bootstrap.yaml`](packs/movie-dw/bootstrap.yaml)，由 `scripts/run_bootstrap.py` 解析后调用 `scripts/loaders/` 下的通用 loader（`pg_load.py`、`hive_load.ps1`、`neo4j_load.ps1`）。也可以在页面「数据集与契约」→「装载数据」里选择目录并一键执行同样的步骤。首次导出 Parquet 需要 PyArrow。若 ETL 缺少导出脚本，使用 movie-dw 自带的导出器和 `-Python` 指定的解释器（默认 `python`），可先在该环境运行 `python -m pip install pyarrow`。强制导出会将已有目录改名为同级的 `.export-*.previous`，核对后可自行清理。旧环境首次添加目录卷后请重新装载一次。

只起基础设施时：

```bash
docker compose -f docker/docker-compose.yml up -d postgres neo4j activemq
docker compose -f docker/docker-compose.yml --profile hive up -d spark
```

| 服务 | 地址 | 凭据 |
|---|---|---|
| PostgreSQL（元数据 `datatrust` + 验收库 `movie_dw_sample`） | `localhost:5432` | `datatrust` / `datatrust` |
| Neo4j（抽样图） | `http://localhost:7474` | `neo4j` / `datatrust123` |
| ActiveMQ 控制台 | `http://localhost:8161` | `admin` / `admin` |
| Spark Thrift Server（Hive 方言） | `jdbc:hive2://localhost:10000/movie_dw` | 无认证 |

数据装载细节见 [`docker/README.md`](docker/README.md)、[`docker/hive/README.md`](docker/hive/README.md)、[`docker/neo4j/README.md`](docker/neo4j/README.md)。

### 2. 启动后端

```bash
mvn -f backend/pom.xml spring-boot:run
```

默认值已经和 Compose 对齐（元数据库 `datatrust/datatrust`、目标 PostgreSQL 密码 `datatrust`、Neo4j `neo4j/datatrust123`）。引擎连接全部来自各 pack 的 `engines/*.yaml`：`password` 写 `${ENV:default}` 占位符（如 `POSTGRES_PASSWORD`、`HIVE_PASSWORD`、`DATATRUST_NEO4J_PASSWORD`），运行时由环境变量解析；其余后端配置用 `DATATRUST_*` 覆盖（见 `docs/runbook.md` §4）。

> 一键装载与「选择目录」原生对话框都在**运行后端的这台桌面**上执行，后端请从本机交互式终端启动。数据目录默认取 `DATATRUST_DATA_DIR` / `DATATRUST_ETL_REPO`（或页面里输入）；页面上只有一个数据目录输入框（同时作为数据目录与 ETL 仓库根目录提交）。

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

### 可选 · AI 生成查询草稿

运行后端前在本机环境中设置 `DATATRUST_AGENT_KEY`，可用 `DATATRUST_AGENT_MODEL` 覆盖默认的 `deepseek-flash`。请勿把密钥写进仓库或前端。未配置时仍可装载、导入、运行并导出报告。

在「数据集与契约」打开 movie-dw 的「AI 生成查询草稿」，选择已装载的引擎，输入“统计电影总数，按作品 ID 去重，输出 movie_count”，点击「生成并下载 ZIP」。需求和授权结构会发送给 DeepSeek，请勿输入敏感信息。

解压到临时目录，审核查询、比较键和 LIMIT。复制查询文件，将用例追加到 `suite.cases`。请从独立可信来源准备 Golden，执行 `python scripts/check_pack.py movie-dw` 后再手动导入。详见[草稿契约](docs/contracts.md#查询草稿)。

---

## 目录结构

```text
datatrust/
├─ backend/                  Spring Boot 应用
│  └─ src/main/java/com/example/datatrust/
│     ├─ catalog/            数据源、数据集、schema
│     ├─ suite/              套件、用例、运行、结果
│     ├─ executor/           查询执行 SPI 与各引擎适配
│     │  ├─ spi/             接口与 DTO（含通用参数绑定 QueryParameters）
│     │  ├─ jdbc/            通用 JDBC 执行器与连接池（type: JDBC，任意 JDBC 库零代码接入）
│     │  ├─ hive/            M3（HIVE）
│     │  ├─ neo4j/           M4（NEO4J）
│     │  └─ fixture/         M3
│     ├─ bootstrap/          页面一键装载（bootstrap.yaml 任务 + 原生目录对话框）
│     ├─ compare/            归一化、比较、差异
│     ├─ assertion/          24 项数据断言
│     ├─ issue/              问题台账与状态机
│     ├─ report/             报告渲染与导出
│     ├─ gate/               PASS / WARN / BLOCK
│     ├─ lineage/            血缘与影响分析
│     ├─ observation/        性能数据导入与对比
│     ├─ web/                REST 控制器与 DTO
│     ├─ config/             引擎/pack 定位、占位符、JMS、OpenAPI、Jackson
│     └─ common/             通用类型与工具
├─ frontend/                 React + Vite UI
├─ packs/movie-dw/           数据集包：套件、规则、引擎、查询、golden、fixture、bootstrap.yaml 与 bootstrap/ 数据文件
├─ packs/_template/          最小可校验的 pack 模板（下划线前缀被扫描忽略）
├─ scripts/                  validate/check_pack、make_golden、import_golden、通用 loaders、run_bootstrap
├─ docker/                   Compose 与初始化脚本
├─ docs/                     架构、分工、契约、流程、扩展指南、AI4SE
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
| [`docs/extending.md`](docs/extending.md) | 如何新增 JDBC 引擎（零 Java）、非 JDBC SPI 引擎、新 pack（`make_golden` + `bootstrap.yaml`） |
| [`docs/workflow.md`](docs/workflow.md) | 分支、PR、会议、DoD、提交规范 |
| [`docs/share.md`](docs/share.md) | 仓库现状、已就绪接口、接入点、已知坑 |
| [`docs/testing.md`](docs/testing.md) | 测试金字塔、Testcontainers、交叉验证、CI 门禁 |
| [`docs/orchestration.md`](docs/orchestration.md) | JMS 异步编排：时序、状态机、幂等/重试/取消/进度 |
| [`docs/runbook.md`](docs/runbook.md) | 环境、命令、端口、常见故障 |
| [`docs/decisions/`](docs/decisions/) | ADR：JMS 而非 JTA、按引擎分工、元数据存储 |
| [`docs/ai4se/`](docs/ai4se/) | 阶段日志、模板、每人记录 |

上游设计文档（工作区根目录）：

- `../DataTrust-项目设计.md`：提案与范围
- `../DataTrust-技术设计-详细版.md`：实体、算法、API、排期
- `../DataTrust-项目结构与分工.md`：分工讨论稿

---

## 当前状态

> 更新：2026-12-22（P0 可扩展性改造 + A2 报告导出；三引擎全 LIVE 运行 #14：33/33 PASS、24/24 断言 PASS、Gate PASS score 100）

- [x] 目录骨架、Maven、Spring Boot、Flyway（V1–V5，14 张表）
- [x] `QueryExecutor` SPI + 三个深度块端口（`ComparisonEngine` / `RunOrchestrator` / `LineageService`）
- [x] 数据源注册（`EngineRegistry`）、套件导入、单条用例执行链（`CasePlanner → CaseRunner → ResultRecorder`）
- [x] 一致性比较引擎（归一化、行哈希、容差匹配、字段级差异）与 PostgreSQL 执行器 + 11 条查询 + 24 条规则（M2，PR #2 已合入）
- [x] Neo4j 执行器 + 12 条 Cypher + 血缘/影响分析（M4，已合入）
- [x] 问题台账（4 态 + 自动建单/关闭）、Gate 评估、差异视图、契约包状态面板
- [x] React 前端 6 页接真实 API（覆盖页由 `/api/lineage/coverage` 与 `/api/lineage/.../impact` 驱动）
- [x] Docker Compose（PostgreSQL / Neo4j / ActiveMQ；`--profile hive` 追加单机 Spark 3.5.1）
- [x] CI：`mvn verify`、`npm run build`、compose config、`validate_pack.py`
- [x] 17 条契约 / 33 个实现声明（postgres 11 / hive 10 / neo4j 12）；19 个真实 golden；`movie_dw_sample` 装载脚本
- [x] 分工、契约 v1.1、流程、任务卡、开工说明、AI4SE 五阶段索引与 commit 存档
- [x] **JMS 异步编排**（`JmsRunOrchestrator`：幂等、部分失败、重试/DLQ、取消、进度）+ Hive 执行器（live/fixture 双轨）+ 10 条 Hive 查询 + 10 个 recorded fixture + observation 导入/查询（M3，PR #3 已合入）
- [x] 24 条断言的通用执行器（`assertion/`：`RulePackLoader` → `AssertionExecutor` → `AssertionService`，运行收尾按「断言 → 同步问题台账 → 判 Gate」执行，`scope: sample`）
- [x] 覆盖与影响页接入真实 `/api/lineage/*`（覆盖矩阵、节点影响链、Mermaid 导出）
- [x] 可复现的 Docker 抽样数据环境：`scripts/bootstrap_demo.ps1`（PG `movie_dw_sample` + Neo4j 抽样图 + Spark sample 表，全部由 compose 管理；`sparkdata` 保存 Parquet，`sparkcatalog` 保存 Derby 元数据）
- [x] **P0 可扩展性**：引擎类型/语言字符串化（无枚举白名单）+ 通用 `JdbcQueryExecutor`/`JdbcConnections`；`tables` 写入 `suite.yaml` 替代 `MovieTables`；`scripts/check_pack.py`、`packs/_template/`、`scripts/make_golden.py`；通用 loader + `bootstrap.yaml` + `run_bootstrap.py`；页面一键装载（现代文件夹选择框、异步日志轮询）
- [x] 报告导出（A2，`GET /api/reports/{runId}?format=json|md` + 运行抽屉 / 证据页导出按钮；粒度仅一次运行，每次渲染覆盖 `report` 表同一 `(run_id, format)` 行）
- [x] **Gate 策略文件加载（A5）**：`GatePolicyLoader` 运行时读取 `packs/<packId>/gate.yaml`（缺失回落内置默认策略），`GateService` 按运行所属 pack 加载策略并把 `source` / `exitCodes` 写入快照，`GateEvaluator` 按开关判定

范围与“明确不做”清单见 `../DataTrust-项目设计.md`。
