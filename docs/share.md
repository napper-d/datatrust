# 共享说明 · 仓库现状与接入点

> Owner：M1 ｜ 最后更新：2026-12-22 ｜ 对应分支 `feat/extensible-p0`（P0 可扩展性改造 + A2 报告导出已完成，三引擎全 LIVE 运行 #14 已通过）
> 这篇只回答一件事：**现在仓库里什么已经能用、怎么接、什么还是空的**。
> 任务分配看 [tasks/](tasks/)，接口定义看 [contracts.md](contracts.md)，跑起来看 [runbook.md](runbook.md)。

## 1. 一句话现状

套件导入、异步运行（JMS 编排）、三引擎执行器（PostgreSQL / Hive / Neo4j）、比较层、血缘分析、问题台账、Gate 判定、前端 6 页已经打通并接真实 API。
契约包（`packs/<id>/`）有就绪检查接口和界面：左侧数据集按钮会告诉你文件该放哪、现在差什么。
M2（比较引擎 + PostgreSQL + 24 条规则）、M3（JMS 编排 + Hive 执行器 + fixture 回放 + observation）、M4（Neo4j + 血缘）均已合入 `main`（PR #2 / PR #3 / `bb83af6`）。
24 条断言的通用执行器已接入运行收尾（A1，`f50a708`：`scope: sample`，`movie_dw_sample` 上 24 条全部 PASS）；覆盖页已接真实 `/api/lineage/*`（A3，`7555bd3`）。
**2026-12-22 A2 报告导出**（`163bec8`）：`GET /api/reports/{runId}?format=json|md` + 运行抽屉 / 证据页「导出 JSON」「导出 Markdown」；粒度仅一次运行，每次重新渲染并覆盖 `report` 表同一 `(run_id, format)` 行；契约见 `docs/contracts.md` §9.8，手动验收清单见 `docs/test-flow.md`。

**2026-12-22 环境修复**：所有容器（`postgres` / `neo4j` / `activemq` / `spark`）统一由 compose 管理，抽样数据用 `scripts/bootstrap_demo.ps1` 一键装载；本机真实运行 #13 首次三引擎全 `LIVE` 全绿：33/33 实现 `PASS`（PG 11 / Neo4j 12 / Hive 10）、24/24 断言 `PASS`、Gate `PASS`（score 100）；P0 后运行 #14 同样全绿。

**2026-12-22 P0 可扩展性**（分支 `feat/extensible-p0`，4 个提交 `dc840f2` → `ac05d89` → `1efad3c` → `bb75b15`，文档收尾随后）：
- 引擎类型/语言改为字符串，删除 `EngineType`/`QueryLanguage` 枚举与 `executor/postgres/*`；`type: JDBC` 走通用 `JdbcQueryExecutor` + `JdbcConnections`，新 JDBC 数据库零 Java 接入。
- `tables` 写入 `suite.yaml`（`LineageServiceImpl` 动态读用例 `tables` 与套件 `implementations`），删除 `MovieTables`。
- `scripts/check_pack.py`（任意 pack 通用校验）、`packs/_template/`、`scripts/make_golden.py`（只编码/校验/登记来源，不执行 SQL）；`validate_pack.py` 改为 `check_pack.py movie-dw` 薄封装。
- 通用 loader（`scripts/loaders/pg_load.py` / `hive_load.ps1` / `neo4j_load.ps1`）+ `packs/movie-dw/bootstrap.yaml` + `scripts/run_bootstrap.py` / `bootstrap_pack.ps1`；原三个装载脚本改为兼容薄封装；DDL/SQL 迁入 `packs/movie-dw/bootstrap/`。
- 页面一键装载：`BootstrapService` + `/api/packs/{id}/bootstrap*` + 原生目录对话框 `/api/system/*` + 前端 `PackBootstrap`。
- 扩展步骤见 [`extending.md`](extending.md)。

> 仍为空的是：`GateService` 仍用默认策略、未读 `gate.yaml`（已拍板延后）。
Hive 默认 `demoMode: live`（需要 HiveServer2 装好抽样数据）；切 `fixture` 可离线回放 recorded fixture，但按 Gate 策略 RECORDED 证据最多 `WARN`。

## 2. 已经能用的 API

| 方法 | 路径 | 行为 |
|---|---|---|
| POST | `/api/suites/import?packId=movie-dw` | 解析 `packs/movie-dw/suite.yaml`，幂等导入；当前 17 用例 / 33 实现 |
| GET | `/api/suites` | 套件列表 |
| GET | `/api/suites/{id}/cases` | 契约目录（engines / owners / golden / params / tables / 实现数） |
| GET | `/api/engines` | 已注册引擎（启动时从 `packs/*/engines/*.yaml` 自动导入） |
| GET | `/api/packs` | `packs/` 下每个契约包的就绪检查（用例数、golden、查询文件、rules、engines、gate、bootstrap.yaml、是否已导入） |
| GET | `/api/packs/{id}/bootstrap` | 一键装载计划（步骤、默认数据目录/ETL 仓库目录、最近任务、是否可用） |
| POST | `/api/packs/{id}/bootstrap` | 启动异步装载任务（`dataDir/etlRepo/steps/force` 均可选）；同 pack 并发 409 |
| GET | `/api/packs/{id}/bootstrap/jobs/{jobId}` | 装载任务状态与日志（`RUNNING/SUCCEEDED/FAILED`、`exitCode`、`log`） |
| POST | `/api/system/choose-directory` · `/choose-file` | 由后端在本机桌面弹出原生选择框，返回 `{selected, path?}` |
| POST | `/api/system/open-directory` | 在系统文件管理器中打开目录 |
| POST | `/api/runs` | 创建运行，返回 202；缺省用最近导入的套件 |
| GET | `/api/runs` | 最近运行（含 `gate / passed / failed / error / passedCases / failedCases / errorCases / engines` 汇总；前者按实现项、后者按用例） |
| GET | `/api/runs/{id}` | 摘要 + 进度 + 各状态计数 |
| GET | `/api/runs/{id}/results` | 逐条结果 |
| GET | `/api/runs/{id}/diff` | 按用例聚合的跨引擎差异视图（golden 与各引擎并排）；无差异时为空数组 |
| GET | `/api/runs/{id}/assertions` | 可靠性断言结果（运行收尾按 `rules.yaml` 写入 24 条，`scope: sample`） |
| POST | `/api/runs/{id}/cancel` | 取消运行 |
| GET | `/api/reports/{runId}?format=json\|md` | 导出单次运行报告（默认 `json`；JSON `application/json;charset=UTF-8`，Markdown `text/markdown;charset=UTF-8`；每次重新渲染并覆盖 `report` 表同一 `(run_id, format)` 行；未知运行 404，非法格式 400） |
| GET | `/api/issues` | 问题列表，可按 status / caseId / engine 过滤 |
| POST | `/api/issues` | 人工登记问题（201）；不写 `dedup_key`，不会被自动关闭 |
| GET | `/api/issues/{id}` | 问题详情 |
| GET | `/api/issues/{id}/events` | 流转记录（时间正序） |
| PATCH | `/api/issues/{id}` | 状态流转；非法流转 409 |
| POST | `/api/gates/evaluate` | 同步问题台账 + 判定 Gate，返回 `PASS / WARN / BLOCK` |
| GET | `/api/gates/{runId}` | 最近一次 Gate 结论；没有时 404 |
| POST | `/api/observations/import` | 导入 bench `summary.csv`（`text/csv` 或 `text/plain`），每条写一条 `observation` |
| GET | `/api/compare` | 按 `runId` / `engine` / `caseId` 过滤已导入的性能观测 |
| GET | `/api/lineage/{nodeId}/impact` | 下游影响分析（`maxDepth` 默认 6，如 `contract:B05`、`finding:9`；非数字或负数 400） |
| GET | `/api/lineage/coverage/{suiteId}` | 契约 × 引擎覆盖矩阵（区分未声明 / 未执行 / 已跳过 / 最近结果状态） |
| GET | `/api/lineage/mermaid/{suiteId}` | 套件血缘的 Mermaid `flowchart LR` 文本（`text/plain`） |

错误体统一为 `{code, message, details, traceId}`，映射见 `docs/contracts.md` §7。

## 3. 三个深度块怎么接

### 3.1 执行器（`executor/spi/QueryExecutor`）

```java
String engineType();               // 大写，与 engine_profile.type 对应，例如 "JDBC"
QueryResult execute(QueryRequest request);
```

实现成 Spring Bean 即可被发现，`engineType()` 决定它服务哪个引擎类型（`CaseRunner` 启动时收集所有 Bean 建路由表）。
`type: JDBC` 已由通用 `JdbcQueryExecutor` 覆盖：新 JDBC 数据库只需写 `engines/<name>.yaml`，不需要写 Java。
非 JDBC 引擎写一个实现类即可，步骤见 [`extending.md`](extending.md) §2。
约束：只读、有超时与行数上限、异常统一包成 `QueryExecutionException`。
执行器只返回结果；写 `test_result` 是编排层的事。

`QueryResult` 第五个字段 `evidenceSource`（v1.1 新增，默认 `LIVE`）必须如实填：
连真实库 → `LIVE`；回放 `fixtures/recorded/` → `RECORDED`；测试假数据 → `SYNTHETIC`。
Gate 据此判定，`SYNTHETIC` 不得进入验收运行。旧的四参数构造器仍可用。

### 3.2 比较层（`compare/ComparisonEngine`）

```java
ComparisonOutcome compare(ComparisonInput input);
```

纯函数，不碰数据库。`ComparisonOutcome.diff` 由 `ResultRecorder` 序列化进 `test_result.diff`，
形状见 `docs/contracts.md` §9.1（`missing / extra / mismatched / expectedRows / actualRows`）。

相等判断请用 `compare/ValueEquality`，不要自己写一套：差异页也用同一份规则判定哪一格不同，
两边不一致会出现「Gate 说 PASS、差异页说 MISMATCH」。规则是 `null` 只等于 `null`、
数值按 `|a-b| <= tolerance * max(1,|a|,|b|)`、其余按 `trim + lowercase`。

### 3.2.1 差异视图（`suite/CaseDiffComposer`）

`GET /api/runs/{id}/diff` 不读 `test_result.diff`，而是读每个引擎的 `test_result.actual`
（按契约列顺序对齐后的实际行），按 `suite.yaml` 的 `key` 列把行对齐，与 golden 并排输出。
`ERROR` / `SKIPPED` 的引擎会列进 `unavailable`，不参与判定。
形状见 `docs/contracts.md` §9.1.1；`key` 字段见 §3。

### 3.3 编排（`suite/RunOrchestrator`）

```java
void submit(long runId);
void cancel(long runId);
RunProgress progress(long runId);
```

注册一个 Bean，`FallbackRunOrchestrator` 会自动失效（`@ConditionalOnMissingBean`），
不需要改任何调用方。约束：`submit` 幂等；单条用例 `ERROR` 不改变整体 `SUCCESS`；
`cancel` 后 5 秒内变 `CANCELLED`。

> 现状（M3 已交付，PR #3 `87ed5d0`）：`suite/JmsRunOrchestrator` 已注册为 `@Service`，兜底自动失效；
> 时序、状态机、重试/DLQ、取消与已知限制见 [`orchestration.md`](orchestration.md)。

**遍历用例时不要自己执行查询**，调用组装层已经交付的原子步骤：

```java
CaseOutcome outcome = caseRunner.run(run, suite, queryCase, "postgres");
```

它串起「组装计划 → 执行 → 列对齐 → 比较 → 写 `test_result`」，失败也只会落成一条 `ERROR`，
不会抛给编排层。`CaseOutcome.status` 可直接用于更新进度。你只需要管遍历、并发/重试、进度与收尾。
`ResultRecorder` 是 `test_result` 的唯一写入口，不要在编排层直接 save。

收尾只调一个方法：

```java
acceptanceService.onRunFinished(runId);
```

顺序固定为「跑断言（`AssertionService`）→ 同步问题台账 → 判 Gate」，这样 Gate 能看到本次失败刚建的 `OPEN` 问题。
`POST /api/gates/evaluate` 走的是同一个入口。

### 3.4 血缘（`lineage/LineageService`）

```java
CoverageMatrix coverage(long suiteId);
ImpactResult impact(String nodeKey, int maxDepth);
String toMermaid(long suiteId);
```

`nodeKey` 形如 `contract:B05`、`table:product`；影响分析只向下游走，默认深度 6。
表节点来自各用例 `suite.yaml` 的 `tables`（`MovieTables` 已删除）；引擎列来自套件的 `implementations`。
M4 已交付 `LineageServiceImpl`（基于平台 PostgreSQL 中的验收证据构建临时图，不要求 Neo4j 在线），
见 [`lineage.md`](lineage.md)；前端覆盖页已接入 `/api/lineage/coverage` 与 `/api/lineage/.../impact`（A3，`7555bd3`），不再按 `caseId` 汇总问题推导证据链。

### 3.5 断言（M2 的 24 项规则）

`assertion/RulePackLoader → AssertionExecutor → AssertionService` 已实现（A1，`f50a708`）：
运行收尾时按 `packs/<id>/rules.yaml` 对规范库 `movie_dw_sample` 执行 24 条规则，
按 `(run_id, rule_id)` 覆盖写入 `assertion_result`，`evidence` 带 `scope: "sample"` 与规则来源；
`GET /api/runs/{id}/assertions` 返回结果，证据页标注「smoke · 抽样库」。
断言层目前只做记录、不自动建单；`AssertionResult` 没有 `layer` 字段，前端把断言一律当 `RELIABILITY` 显示。

## 4. 数据库现状

- Flyway V1–V5 已应用，14 张表（V5 只给 `test_result` 加了 `actual` 列）。
- `engine_profile` 在启动时从 `packs/*/engines/*.yaml` 幂等 upsert（`postgres` / `hive` / `neo4j`），
  不需要再手工插行；密码只存 `${ENV}` 占位符，明文不入库。`GET /api/engines` 可核对。
  `postgres` 的 `type` 为 `JDBC`（通用 JDBC 执行器），`neo4j` 的配置含 `uri/username/passwordRef` 占位符（默认值与 compose 一致）。
- 目标库：验收运行必须连**抽样数据**（与 golden 的 `20261202-sample` 对齐）。
  - PostgreSQL：`movie_dw_sample`（product 10,228 / review 63,740），`packs/movie-dw/engines/postgres.yaml` 已指向它；
    目标库密码优先取环境变量 `POSTGRES_PASSWORD`，未设置时回退到 `application.yml` 的默认值 `datatrust`。
  - Neo4j：compose 管理的 `datatrust-neo4j`（卷 `datatrust_neo4jdata`）内是抽样图（94,790 节点 / 141,163 关系），
    由 `docker/neo4j/load_sample.ps1` 导入；后端连接用 `DATATRUST_NEO4J_*`（默认与 compose 一致）。
  - Spark/Hive：compose 的 `datatrust-spark`（卷 `datatrust_sparkdata`）内是 sample 表（10 张表 / 178 分区），
    由 `docker/hive/load_sample.ps1` 装载。
  - 一条命令重建三套数据：`powershell -ExecutionPolicy Bypass -File scripts/bootstrap_demo.ps1 -EtlRepo <ETL 仓库>`（内部调用 `scripts/bootstrap_pack.ps1 -Pack movie-dw` 执行 `packs/movie-dw/bootstrap.yaml` 的三个步骤：`postgres` / `neo4j` / `hive`）；
    页面「数据集与契约」→「装载数据」执行同一份 `bootstrap.yaml`；细节见 [`docker/README.md`](../docker/README.md)、[`runbook.md`](runbook.md) §2 与 [`extending.md`](extending.md)。
  - 本机 `movie_dw` 是全量数据，只能用于展示，不能用来跑验收，否则 33 个实现会因数据范围不同全部误报。
- `test_suite=1`、`query_case=17`、`engine_profile=3` 是导入后的正常基线。
  运行 / 结果 / 问题 / Gate 表在空库上应为空；本地若跑过演示种子，按下面的顺序清理。
- 除 `report` 随 `test_run` 级联删除外，其余表之间没有级联删除。手工清理顺序：
  `issue_event → issue → gate_result → assertion_result → test_result → test_run`（`report` 由外键级联清掉，也可在删 `test_run` 前手动 `DELETE FROM report`）。

## 5. 验证过什么（可复现）

| 命令 | 结果 |
|---|---|
| `mvn -B -f backend/pom.xml test` | **239 tests**, 0 failures, 0 errors, 0 skipped（2026-12-22 A2 后全量回归，4:05；不设 `POSTGRES_PASSWORD`/`DATATRUST_DB_PASSWORD`，避免 `SuiteAndRunApiTest` 真实运行拖慢） |
| `cd frontend && npm run build` | 45 modules，built |
| `python -X utf8 -B scripts/check_pack.py` | `[movie-dw] OK: 17 cases, 33 implementations (hive 10 / neo4j 12 / postgres 11), 19 golden, 10 recorded fixtures, 0 dev fixtures, 24 rules, 3 bootstrap steps`；`check_pack.py packs/_template` 同样 OK |
| `python -X utf8 -B scripts/run_bootstrap.py --pack movie-dw --data-dir <ETL> --etl-repo <ETL> --dry-run` | 解析出 3 条正确的 loader 命令 |
| `powershell -ExecutionPolicy Bypass -File scripts/bootstrap_pack.ps1 -Pack movie-dw -DataDir <ETL> -EtlRepo <ETL>` | exit 0（约 9 分钟）；PG 重建 + 10 表行数一致 + 3 派生表；Neo4j 5 节点文件 + 4 关系文件；Hive 10 表 / 178 分区 |
| `POST /api/packs/movie-dw/bootstrap`（`steps: ["postgres"]`） | 异步任务 `SUCCEEDED` exit 0，日志含 10 表行数核对与 3 派生表；未知 pack 404、未知 job 404、未知步骤/不存在目录 400 |
| 真实运行 #13（三引擎全 `LIVE`） | `RUN SUCCESS 17/17`；33/33 `PASS`（PG 11 / Neo4j 12 / Hive 10）；24/24 断言 `PASS`；Gate `PASS`，BLOCKER 0 / WARNING 0，score 100 |
| `GET /api/reports/14?format=json` / `?format=md` | 200；`Content-Type` 分别为 `application/json;charset=UTF-8` / `text/markdown;charset=UTF-8`，`Content-Disposition: attachment; filename="datatrust-run-14.json|md"`；JSON 顶层 9 字段、conformance 33 / reliability 24、summary 33/33 + 24/24、gate `PASS` score 100；Markdown 五节齐全；#12 / #9 如实写 `BLOCK` 与理由节选 |
| 报告负向与重复导出 | 未知运行 404 `NOT_FOUND`；`format=pdf` 400 `INVALID_REQUEST`（`details.allowed=["json","md"]`）；重复导出后 `report` 表每个 `(run_id, format)` 仍只有 1 行 |
| 浏览器实测报告导出（T3.1–T3.3） | 运行抽屉与证据页点「导出 JSON」/「导出 Markdown」均下载 `datatrust-run-14.json`（40298 B）/ `datatrust-run-14.md`（6942 B），toast「报告已导出：…」，无 console error |

**已验证**：真实三引擎端到端全绿运行（上述运行 #13 / #14）；`AssertionSampleIT` 单独跑通 24 条规则；
覆盖页的矩阵、节点详情、表影响链与 Mermaid 导出在浏览器中实测通过；报告导出（A2）的接口、浏览器下载与负向路径已实测。
**未验证 / 未实现**：`GateService` 读取 `gate.yaml`（A5 未实现）；其他环境（非本机）按 `runbook.md` 从零复现由用户全流程测试确认。报告导出（A2）已实现并通过接口与浏览器实测（T3.1–T3.3、T3.7、T3.8），完整手动清单见 `docs/test-flow.md`。
比较层、JMS 编排、fixture 回放、血缘分析已有测试覆盖（见 `docs/testing.md` 与 `docs/ai4se/`）。

`GET /api/runs/{id}/diff` 的组装有端到端测试（`SuiteAndRunApiTest.diffViewPutsGoldenAndEngineRowsSideBySide`）：
用真实 `golden/B01.json` 造两条结果，改一行的 `entity_count`，断言差异页只报这一行 `MISMATCH`、
另一引擎仍显示原值。真实三引擎跑起来后这条路径不需要改。

## 6. 已知坑

- PowerShell 控制台中文乱码，文件本身是 UTF-8，正常。
- `docker exec -i ... psql` 用管道喂 SQL 会报语法错；先 `docker cp` 再 `psql -f`。
- git 全局代理指向 `127.0.0.1:7890`（没运行）；可用 `127.0.0.1:7897`。
- `GET /api/runs?limit=50` 实际最多 20 条，仓储层先 `findTop20` 再截断。
- 重复导入 `suite.yaml` 不会删除已移除的用例（有历史结果时外键会挡住）。
- `mvn test` 需要 Docker（Testcontainers），首次拉镜像较慢。
- 没有 Gate 结论时前端不请求 `/api/gates/{runId}`，避免控制台 404。
- 差异视图依赖 `query_case.definition.key`；老快照没有这个字段时要重新导入 `suite.yaml`。
- `POST /api/suites/import` 不带 `packId` 时，早期版本会把 `packs/null` 写进套件快照，
  导致差异视图找不到 pack；现已按解析后的目录名回填，旧数据重新导入即可。

## 7. 约定

- 分支、提交、PR、DoD 见 [workflow.md](workflow.md) 与各任务卡。
- 新增端点必须同步 `docs/contracts.md` §7；新增错误码同步 `ErrorCode` 与 §7。
- 文档过期直接改，不保留「历史版本」段落（Git 有历史）。
- 前端不伪造数据：后端没给的字段一律显示 `—` 或空态。
