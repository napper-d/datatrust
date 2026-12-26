# 项目级 AI4SE 记录：五阶段索引

> Owner：M1（汇总）｜ 更新：2026-12-27 ｜ 对应 Assignment B「Project-wide AI4SE Record」
>
> 个人日志：[m1.md](m1.md) · [m2.md](m2.md) · [m3.md](m3.md) · [m4.md](m4.md)
> 阶段 1 细节：[phase-1-scaffold.md](phase-1-scaffold.md) ｜ 设计输入：[inputs/](inputs/) ｜ commit 存档：[commits/](commits/)

本文件把分散在个人日志与提交历史里的记录，按作业要求的五个阶段汇总。每个阶段写清：
**目标 / 让 AI 做了哪些步骤 / 团队产出 / 如何检查 / 证据路径 / Git commit**。
被引用的每个 commit 的 `git show` 输出保存在 [`commits/`](commits/)，由
`scripts/export_ai4se_commits.py` 生成；交付前重新运行一次即可补齐新提交。

**当前进度一览**

| 阶段 | 状态 | 主要日志 |
|---|---|---|
| 1. Requirements（需求与选题） | ✅ 已归档 | `inputs/`、`phase-1-scaffold.md`、`m1.md` |
| 2. Design and planning（设计与规划） | ✅ 已归档 | `phase-1-scaffold.md`、`m1.md`、`m4.md` |
| 3. Implementation（实现） | ✅ 已完成（M2/M3/M4、A1/A3、P0、A2、OpenAPI 收尾、PR #9、pack 补齐 51 实现、测试解耦与 A5 `5906086` 均已完成） | `m1.md`、`m2.md`、`m3.md`、`m4.md` |
| 4. Testing and review（测试与评审） | ✅ 自动化 275 项全绿 + PR 审阅（M2/M4/M3/新 UI/PR #9）+ 真实运行 #14/#15/#17 + run #17 门禁按 gate.yaml 重评；最终彩排待做 | `m2.md`、`m3.md`、`m4.md`、`docs/evidence/` |
| 5. Delivery（交付） | ⏳ 进行中（报告、slides、打包未完成；用户要求先不碰 PDF） | 本文件 §5 |

---

## 1. Requirements（需求与选题）

- **目标**：从 ETL 项目的 `bench` 出发，确定 DataTrust 的定位、复杂度与范围边界——做「服务 + 数据库 + UI + 工作流」的验收平台，而不是 bench 的 Java 复刻。
- **让 AI 做的步骤**（关键 prompt 摘要）：
  - 分析 ETL 项目分工，按数据库纵向拆分 Java 项目的结构与分工（见 `inputs/DataTrust-项目结构与分工.md`）。
  - 把提案落成范围决策：L4 复杂度、明确做减法（不做 JTA / RBAC / 多租户 / 登录 / AI 推荐）。
  - 选定 3 个工程亮点：JMS 事件驱动、全面测试、API 文档。
  - 按「分工细节拆到 `docs/` 与各实现目录 README」初始化仓库，并记录第一阶段 AI4SE（原文见 `phase-1-scaffold.md` §2）。
- **团队产出**：`inputs/` 三份设计文档、`docs/roles.md`、`docs/roadmap.md`、`docs/decisions/ADR-0001`～`ADR-0004`、仓库骨架。
- **如何检查**：
  - 人工判断记录：接受按引擎分工、`QueryExecutor` SPI 形状、目录级 owner、文档分层；修改/拒绝项见 `phase-1-scaffold.md` §4。
  - `mvn -B -f backend/pom.xml -DskipTests package` 编译通过；`npm run build` 通过；`docker compose config --quiet` 通过（2026-12-10）。
  - 范围口径与 ETL 契约对齐：33 个实现项（postgres 11 / hive 10 / neo4j 12）、19 个 golden。
- **证据路径**：[`inputs/`](inputs/)、[`phase-1-scaffold.md`](phase-1-scaffold.md)、`docs/roles.md`、`docs/roadmap.md`、`docs/decisions/`、`packs/movie-dw/suite.yaml`。
- **Git commit**：`07659b7`（初始骨架，含范围与 ADR）、`ecab12b`（导入真实 golden、17 条契约对齐、kickoff）、`3d4811e`（按 ETL 契约确定为 33 个实现）。

---

## 2. Design and planning（设计与规划）

- **目标**：在 4 人并行开工前固定架构、契约、数据模型、所有权与协作流程。
- **让 AI 做的步骤**（关键 prompt 摘要）：
  - 按路线图 §6 的 12 项清单推进「目录发布」：V2 验收模型迁移、14 个实体与 Repository、三个深度块端口、golden 导入脚本、`FakeQueryExecutor`、`docs/kickoff.md`（见 `m1.md` 2026-12-10）。
  - 做全项目一致性审计：修正文档/契约/前端 mock 与迁移的过期表述（`m1.md` 2026-12-11）。
  - 设计评审与修订：4 态问题状态机（`2f59031`）、证据来源分层（`78b62ea`）、单机 Spark 作为 Hive 环境并删除合成 fixture（`067f906`）、契约 v1.1（`b71878b`）。
  - 把任务卡与代码对齐、给 M1 自己补任务卡（`61bb255`）。
- **团队产出**：
  - `docs/architecture.md`、`docs/contracts.md`（v1.1，含 §9 SPI / §9.7 断言口径）、`docs/roles.md`、`docs/roadmap.md`、`docs/tasks/m1–m4.md`、`docs/workflow.md`、`docs/testing.md`、`docs/runbook.md`。
  - 迁移 V1–V5（14 张表）；SPI：`QueryExecutor`、`ComparisonEngine`、`RunOrchestrator`、`LineageService`。
  - 数据口径：`movie_dw` 全量仅展示、`movie_dw_sample` 抽样用于验收；`sample.sqlite` 与 golden 同源。
- **如何检查**：
  - `mvn -B -f backend/pom.xml test` 通过；`python scripts/validate_pack.py` 输出 `17 cases / 33 implementations / 19 golden / 0 recorded / 0 dev`（设计阶段当时尚无 recorded fixture；M3 交付后为 10 recorded）。
  - 本机空库启动后端：Flyway V1–V4 成功、`/actuator/health` 为 `UP`；Markdown 链接检查 0 坏链。
  - 设计取舍均有 ADR 或 `m1.md` 的「接受 / 修改 / 拒绝」记录（如拒绝把 golden 复制成 fixture、拒绝 SQLite 类型直接猜 PG DDL）。
- **证据路径**：[`phase-1-scaffold.md`](phase-1-scaffold.md)、`docs/architecture.md`、`docs/contracts.md`、`docs/decisions/ADR-0001`～`ADR-0004`、`docs/tasks/`、`docs/roadmap.md`、`backend/src/main/resources/db/migration/`、`docs/ai4se/m1.md`。
- **Git commit**：`07659b7`、`ecab12b`、`291be2d`、`3d4811e`、`2f59031`、`78b62ea`、`6f373fe`、`067f906`、`b71878b`、`61bb255`、`b98d3da`。

---

## 3. Implementation（实现）

- **目标**：按「M1 组装层 + M2/M3/M4 三个深度块」把契约落成可运行代码；每条实现都要有测试与验证命令。
- **让 AI 做的步骤**（关键 prompt 摘要）：
  - M1：分组推进套件导入 / 运行接口 / 统一错误模型、Gate 与问题自动建单、前端 6 页接真实 API、人工登记发现、S2/S3/S4 契约接缝、差异视图、契约包面板（`m1.md` 第一组～第九组）。
  - M2：实现比较引擎（归一化、行哈希、浮点容差匹配、字段级差异）、PostgreSQL 执行器、11 条查询、24 条规则、性能优化与交叉验证（`m2.md` 四组记录）。
  - M3：实现 JMS 异步编排（幂等、部分失败、重试/DLQ、取消、进度、收尾调 `AcceptanceService`）、Hive 执行器（live/fixture 双轨）、10 条 Hive SQL 与 10 个真实 Spark 录制的 recorded fixture、`FixtureQueryExecutor`、observation 导入/查询（`m3.md` 认领与 P0–P2 记录）。
  - M4：实现 Neo4j 执行器与图结果归一化、12 条 Cypher、血缘与影响分析、真实套件抽样验证（`m4.md` 两组记录）。
  - 约束：不改冻结接口；不伪造证据（`FallbackRunOrchestrator` 失败而非假装成功）；不跨 owner 越界（M2 对 `ValueEquality` / `CasePlanner` / `CaseRunner` / `GoldenCase` 的必要修改已在评审中记录）。
- **团队产出**（按提交记录）：
  - **M1 组装层**：`8eefe69`（套件导入 / 运行接口 / 统一错误）、`ce1f148`（Gate + 问题同步）、`599792a`（前端接真实 API）、`466482f`（人工登记发现）、`93f791f`（证据来源 + 引擎注册）、`21e3630`（`CasePlanner → CaseRunner → ResultRecorder` 单用例执行链）、`65fcf72`（差异视图 `CaseDiffComposer`）、`30bf253`（运行状态不冒充 Gate）、`9f5a710`（契约包状态面板）、`b98d3da`（`movie_dw_sample` 装载脚本）、`b440752`（关闭 JSP Servlet 注册，修复 hive-jdbc 导致的嵌入式 Tomcat 启动失败）、`f50a708`（A1：24 条断言通用执行器 `RulePackLoader → AssertionExecutor → AssertionService`，收尾顺序改为「断言 → 问题台账 → Gate」，前端证据页标注 smoke）、`7555bd3`（A3：覆盖与影响页接入真实 `/api/lineage/coverage`、`/impact`、`/mermaid`，`/api/suites/{id}/cases` 增加 `tables`）、`dc840f2`（P0：引擎配置化 + 通用 JDBC 执行器 `JdbcQueryExecutor`/`JdbcConnections`，删除 `EngineType`/`QueryLanguage` 枚举与 `executor/postgres/*`）、`ac05d89`（P0：`tables` 进 `suite.yaml`，删除 `MovieTables`；`check_pack.py`、`make_golden.py`、`packs/_template/`）、`1efad3c`（P0：通用 loader `pg`/`hive`/`neo4j` + `bootstrap.yaml` + `run_bootstrap.py`）、`bb75b15`（P0：页面一键装载 `BootstrapService` + 原生对话框 + `PackBootstrap` 前端）、`163bec8`（A2：单次运行 JSON + Markdown 报告导出 `ReportService` / `ReportController` / 前端运行抽屉与证据页导出按钮）、`1349af5`（OpenAPI 收尾：M1 9 个 controller + `DraftController` 的 `@Tag`/`@Operation`/`@Parameter`/成功与错误响应示例，M1 与 M3 共享 DTO 的 `@Schema`，`@Content` 统一 `application/json`，`docs/contracts.md` §7 错误模型与旧端点口径清理）、`fd0164e`（补齐 `movie-dw` 三引擎实现至 51 个）、`cfc7499`（测试期望值从 `suite.yaml` / `rules.yaml` 派生）、`5906086`（A5：`GatePolicyLoader` 运行时读取 `packs/<packId>/gate.yaml`，`GateEvaluator` 按策略开关判定，`GateService` 快照写入 `source` / `exitCodes`）。
  - **M2 PostgreSQL + 比较引擎 + 24 条规则**（PR #2）：`a2ae025`、`19262bc`、`c5ef506`、`5f04ede`、`be001d1`、`0bbd99e`、`7cb4345`、`b2443b0`；**M2 OpenAPI + AI4SE + 文档**（PR #9）：`bb4c6d1`（`RunResultView`/`CaseDiff`/`AssertionResultView` 共 23 个字段 `@Schema`）、`dfed8ad`（`m2.md` 五阶段记录）、`b2607d1`（`compare.md`/`engine-postgres.md`/`queries/postgres/README.md`/`compare/README.md` 同步）。
  - **M3 JMS 异步编排 + Hive + fixture 回放**（PR #3）：`2a11fd6`（JMS 异步编排、Hive 执行器与 10 条 SQL、10 个 recorded fixture、fixture 回放、observation、`docker/hive/*`）、`d7c6bc4`（合并 `origin/main`）。
  - **M4 Neo4j + 血缘**（`feat/m4-lineage`）：`feb8e5b`、`0b4d09c`、`22cc724`、`1271a8d`、`27b21fb`、`e5c2b47`。
  - **合并**：`e44f638`（GitHub PR #2，合入 M2）、`bb83af6`（本地合并 M4，解 2 处冲突）、`87ed5d0`（GitHub PR #3，合入 M3）、`669a555`（PR #6，M4 文档与 OpenAPI）、`f0e9613`（PR #7，M3 文档与 OpenAPI）、`6c513f6`（PR #8，新前端 UI 合并 + 小修）、`8525a8b`（PR #9，合入 M2 OpenAPI 字段说明、AI4SE 五阶段与模块文档）。
- **如何检查**：见 §4；每个提交都有对应的单元/集成测试，`mvn test` 在 A2 收尾时 239 项全绿，最终（`5906086`）**275 项全绿**。
- **证据路径**：`backend/src/main/java/com/example/datatrust/`、`backend/src/test/java/`、`packs/movie-dw/`、`packs/_template/`、`frontend/src/`、`docs/compare.md`、`docs/lineage.md`、`docs/orchestration.md`、`docs/extending.md`、`docs/engine-postgres.md`、`docs/engine-hive.md`、`docs/engine-neo4j.md`、`docs/ai4se/m1.md`、`m2.md`、`m3.md`、`m4.md`。
- **Git commit**：见上；完整清单与 diff 见 [`commits/INDEX.md`](commits/INDEX.md)。
- **交付状态（截至 2026-12-27）**：
  - **M1**：A5 已补齐（`5906086`，`GatePolicyLoader` 读取 `packs/<packId>/gate.yaml`，缺失回落内置默认策略，内容非法报错；快照含 `source` / 8 个开关 / `ignoreSeverity` / `exitCodes`）。24 条断言执行器（A1）、覆盖页接真实接口（A3）、P0 可扩展性、A2 报告导出（`163bec8`）、OpenAPI 收尾（`1349af5`）均已完成；代码逻辑无剩余欠账。
  - **M2 OpenAPI/AI4SE/文档**：已随 PR #9（`bb4c6d1`、`dfed8ad`、`b2607d1`，合并 `8525a8b`）合入；`/api-docs` 41 schemas 的字段全部有 description 与 example（0 个字段缺描述）。
  - **M3/M4 文档与 OpenAPI**：已随 PR #6（`669a555`）、PR #7（`f0e9613`）合入；无其他待收组员交付。
  - **pack 与测试**：`fd0164e` 补齐 51 个实现（17/17/17），`cfc7499` 解耦测试期望值；run #17 为全 LIVE 证据运行（51/51 PASS、24/24 断言 PASS、Gate PASS 100）。

---

## 4. Testing and review（测试与评审）

- **目标**：用可复现的命令证明「实现 vs golden」一致、比较语义正确、回归可防；对队友 PR 做审阅与合并演练，不把未经验证的改动合进 `main`。
- **让 AI 做的步骤**（关键 prompt 摘要）：
  - M2：为比较引擎写 8 类边界单测（NULL、浮点、`-0.0`、行序、重复行、空结果、列顺序、类型不一致）；用抽样库做 11 条查询 + 24 条规则 + golden 反验；写 Python 交叉验证脚本与性能基准（`m2.md`）。
  - M4：用 Testcontainers 跑 12 条 Neo4j 查询的最小数据测试；从 ETL 抽样库导出 CSV，在独立容器导入后逐格比对 12 条查询（`m4.md`）。
  - M1：审阅 `feat/M2` 与 `feat/m4-lineage` 两个分支（静态审阅 + 无 Docker 测试），Docker 恢复后在两条分支与合并演练分支上重跑全量测试与集成测试，记录审阅发现。
  - M1：审阅 PR #3（`feat/m3-orchestration`）：核对 GitHub PR 状态与 4 项 CI 检查、本地合并演练（无冲突）、通读编排/Hive/fixture/observation 代码与测试、校验 10 个 recorded fixture 的 `queryHash` 与行数、扫描新增文件凭据与本机路径，并在合并演练树上跑全量测试。
- **团队产出与检查结果**：
  - 合并后的 `main`（`bb83af6`）：`mvn -B -f backend/pom.xml test` → **170 tests，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**（2026-12-18，Docker 可用）。
  - 合并后的 `main`（`87ed5d0`，含 PR #3）：`mvn -B -f backend/pom.xml test` → **207 tests，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**（2026-12-21，Docker Desktop 29.9.2 + Testcontainers PostgreSQL 16 + 真实内嵌 ActiveMQ）。新增测试类：`RunOrchestratorTest`（10）、`OrchestratorAutoConfigurationTest`（2）、`JmsRunOrchestratorMessagingTest`（1）、`FixtureQueryExecutorTest`（6）、`RecordedHiveFixturesTest`（1）、`HiveQueryExecutorTest`（7）、`HiveSqlTest`（5）、`ObservationServiceTest`（4）、`CaseRunnerTest`（11）、`SuiteAndRunApiTest`（17）。
  - 合并后的 `main`（`7555bd3`，含 A1 断言执行器与 A3 覆盖页）：`mvn -B -f backend/pom.xml test` → **220 tests，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**（2026-12-21）。新增测试类：`RulePackLoaderTest`（4）、`AssertionExecutorTest`（5，Testcontainers 真实 PostgreSQL）、`AssertionServiceTest`（3）、`AcceptanceServiceTest`（1，`InOrder` 断言→问题→Gate）；`LineageServiceTest` 补 coverage/mermaid 断言；`SuiteAndRunApiTest` 改为轮询等待运行终态与收尾写入的 24 条断言（Hive 不可达时 JDBC 重试约 60 秒，等待上限 120 秒）。
  - 分支复核：`feat/M2` 156 tests 全绿；`feat/m4-lineage` 101 tests 全绿；合并演练 `473b24a` 与 `main` 合并结果树逐字节一致；`feat/m3-orchestration` 的 PR #3 在 GitHub 上 4 个检查全部 success（backend / frontend / compose / pack）。
  - 集成测试（显式运行）：`PostgresSampleIT` **36** 项（24 条规则 + 11 条查询 + 1 个 golden 变体，跑在真实 `movie_dw_sample` 上）；`ComparisonBenchmarkIT` **1** 项；`Neo4jSampleIT` **12** 项（抽样 CSV 导入临时 Neo4j，271 行 / 943 单元格一致）；`AssertionSampleIT` **1** 项（A1 断言执行器对真实 `movie_dw_sample` 跑 24 条规则全部 PASS，`scope=sample`）。
  - 真实运行验证（A1/A3）：本机元数据库跑一次运行（17 用例 / 33 实现）→ 收尾写入 24 条断言全部 PASS（`movie_dw_sample`）；33 条结果中 PG 11 PASS、Neo4j 1 PASS + 11 FAIL（现场容器仍是全量图，与抽样 golden 不匹配）、Hive 10 ERROR（HiveServer2 未启动），Gate `BLOCK`；浏览器实测覆盖页矩阵、节点详情、表影响链与 Mermaid 导出（`GET /api/lineage/mermaid/1` 返回 `text/plain`）。
  - 契约包校验：`python scripts/validate_pack.py` → `17 cases, 33 implementations (postgres 11 / hive 10 / neo4j 12), 19 golden, 10 recorded fixtures, 0 dev fixtures`；10 个 recorded fixture 的 `source=recorded`、`engineVersion=Spark 3.5.10`、`queryHash` 与当前 SQL 一致、行数与 golden 相同。
  - M2 交叉验证与性能证据：`docs/evidence/m2-stage6/`（12 组交叉验证 336 行哈希与逐行比对 100% 一致；万行无键比较中位数约 89 ms，低于 1000 ms 阈值；B09 中位数 193 → 142 ms）。
  - 评审记录：M1 审阅两条 PR，确认无硬编码路径/明文密码、未触碰 `pom.xml`/前端/`contracts.md`；记录 3 条不阻塞发现——M2 修改了 M1 组装层 4 个文件（合理但跨 owner）、Neo4j 连接走 `spring.neo4j.*` 不读 `engine_profile`、`docs/compare.md` 一句与 `CaseRunner` 的 `mapByColumnName` 分支不符。
  - 环境修复与 P0 复验：`scripts/bootstrap_demo.ps1 -EtlRepo <ETL>` exit 0（compose 管理三引擎抽样环境）；真实运行 #13 三引擎全 `LIVE` 全绿（33/33 PASS、24/24 断言 PASS、Gate PASS score 100）；P0 后全量 `mvn test` **230 tests，0 failures / 0 errors / 0 skipped**（2026-12-22）；`check_pack.py` 对 `movie-dw` 与 `packs/_template` 均 OK；`bootstrap_pack.ps1 -Pack movie-dw` 三步骤真实跑通（PG 10 表 + 3 派生表、Neo4j 5 节点 + 4 关系文件、Hive 10 表 / 178 分区）；页面一键装载接口 `POST /api/packs/movie-dw/bootstrap`（`steps:["postgres"]`）任务 `SUCCEEDED exit 0`，错误分支 404/400 验证；真实运行 **#14** 三引擎全 `LIVE`：33/33 PASS、24/24 断言 PASS、Gate PASS score 100。原生对话框在自动化 shell 中阻塞于 `ShowDialog`，选中回传/取消路径需用户桌面手动确认（如实记录）。
  - 评审记录（PR #3）：M1 接受 M3 对 M1 目录的 4 处改动（`CaseRunner` 一处 catch、`SuiteAndRunApiTest` 异步适配、`pom.xml` 加 `hive-jdbc:3.1.3:standalone`、测试 `application.properties` 默认关闭 listener）；记录不阻塞小发现——`ObservationService.importSummaryCsv` 传不存在的 `runId` 触发外键异常（500）、`docker/hive/load_sample.ps1` 与 compose `datatrust-spark` 未实测（M3 已如实标注）、取消时正在执行的阻塞查询无法保证立刻停止（已写入 `docs/orchestration.md` §4.4）。合并后由 M1 顺手修正 `m3.md` commit 回填、`docs/README.md` 索引、`orchestration.md` 测试数。
  - 通过率分母修复（`b8a7aaa`）：用户发现概览显示「用例通过率 194%」。定位为 `RunSummary.passed`（实现项 33）被前端除以 `cases`（用例 17）；新增 `passedCases/failedCases/errorCases` 按用例聚合，前端改用对应用例计数。新增 `RunServiceSummaryTest`；全量 `mvn test` **231 tests，0 failures / 0 errors / 0 skipped**；真实 API 运行 #14 返回 `passedCases=17/17`，历史 #12 返回 `passedCases=6, errorCases=11`。
  - A2 报告导出验证（`163bec8`）：`ReportServiceTest`（4）+ `MarkdownReportRendererTest`（2）+ `SuiteAndRunApiTest`（+2）→ 全量 `mvn test` **239 tests，0 failures / 0 errors / 0 skipped**（4:05）；`npm run build` 45 modules。接口实测运行 #14：JSON 200 `application/json;charset=UTF-8`（40298 B，顶层 9 字段，`gate.decision=PASS` score 100，summary 33/33 + 24/24，conformance 33 / reliability 24）、Markdown 200 `text/markdown;charset=UTF-8`（6942 B，五节齐全）；#12 / #9 如实写 `BLOCK` 与理由节选；未知运行 404、`format=pdf` 400；重复导出后 `report` 表每个 `(run_id, format)` 仍只有 1 行。浏览器实测 T3.1–T3.3：运行抽屉与证据页导出均下载 `datatrust-run-14.json` / `.md`、toast 正确、无 console error。
  - 合并冲突处理：`GoldenCase.java`（同一 null 参数修复，合并注释）、`SuiteAndRunApiTest.java`（M4 动态状态计算 + M2 postgres 11 断言 + `distinct()`），合并后测试通过；PR #3 合并演练无冲突。
  - M3/M4 文档收尾 PR 审阅与合并（2026-12-23）：PR #6（M4 `221d3d0`）与 PR #7（M3 `363901d`/`8ea7e25`/`7ad5772`）只改注解与文档、无逻辑改动；合并到 `main` 后 `f0e9613`，基线全量 `mvn test` **253 tests，0 failures / 0 errors / 0 skipped**，`/api-docs` 30 paths / 35 operations / 40 schemas。审阅意见见仓库外 `PR-M3-M4-审阅意见-20261223.md`。
  - 新前端 PR 审阅与合并（2026-12-24）：分支 `codex/report-ui-local`（`8c23ced`，Scilana）把前端升级为 8 页新 UI 并新增只读分页端点 `GET /api/runs/{id}/cases/{caseId}/rows`；在临时 worktree 上演练合并（仅 `RunController.java` 一处冲突）、跑合并态全量测试与浏览器走查（8 页 0 console error）。合并提交 `6c513f6` 内顺手小修：`History.jsx` 空态崩溃、`GlobalExceptionHandler` 缺参/类型错 400、`rows` 的 OpenAPI 注解、`CASE_DIFF_EXAMPLE`/`goldenVersion` 示例、`m3.md` 提交号回填、`contracts.md` §9.6 页面名、CI 加 `npm test`。合并后全量 `mvn test` **253 tests，0 failures / 0 errors / 0 skipped**（2026-12-24 02:12）；`npm test` 6 pass、`npm run build` 成功、`validate_pack.py` OK；`/api-docs` 31 paths / 36 operations / 41 schemas。审阅意见见仓库外 `PR-UI-审阅意见-20261223.md`。
  - M2 OpenAPI/AI4SE/文档 PR 审阅与合并（2026-12-26）：PR #9（分支 `docs/m2-openapi-ai4se`，3 个提交 `bb4c6d1`/`dfed8ad`/`b2607d1`）只给 3 个读响应 DTO 补 23 个字段 `@Schema`、补 `m2.md` 五阶段记录、同步 4 个模块文档，未触碰共享文件、Java 逻辑、依赖或迁移；对照 `CaseDiffComposer`/`AssertionExecutor`/`AssertionService`/`GateEvaluator`/`JdbcConnections`/`JdbcQueryExecutor` 逐项核实示例与描述，4 个 Markdown 链接 0 坏链。`--no-ff` 合并 0 冲突（`8525a8b`），回填 `m2.md` 合并号。合并态全量 `mvn test` **253 tests，0 failures / 0 errors / 0 skipped**（2026-12-26 15:09:40，耗时 06:13，Docker 可用，`SuiteAndRunApiTest` 19 项实际执行）；`validate_pack.py` OK；`/api-docs` 31 paths / 36 operations / 41 schemas，**0 个 schema 字段无 description**；运行 #15 的 `results`/`assertions`/`diff` 返回与注解一致。审阅意见见仓库外 `PR-M2-审阅意见-20261226.md`。
- **证据路径**：`docs/testing.md`、`docs/evidence/m2-stage6/`、`backend/src/test/java/`、`.github/workflows/ci.yml`、`docs/compare.md`、`docs/orchestration.md`、`docs/engine-postgres.md`、`docs/engine-hive.md`、`docs/engine-neo4j.md`。
- **Git commit**：`0bbd99e`（基准 + 交叉验证 + 证据归档）、`1271a8d`（抽样数据 IT）、`22cc724`（包状态测试）、`65fcf72`（差异端到端测试）、`e44f638`、`bb83af6`（M2/M4 评审与合并）、`2a11fd6`、`d7c6bc4`、`87ed5d0`（M3 实现、合并 main、PR #3 合并）、`f50a708`（A1 断言执行器测试 + `SuiteAndRunApiTest` 异步等待）、`7555bd3`（A3 覆盖页与 `LineageServiceTest` coverage/mermaid 断言）、`a24f34b`（环境可复现性修复）、`dc840f2`、`ac05d89`、`1efad3c`、`bb75b15`（P0 可扩展性 4 个模块；全量测试 230 项、三引擎真实运行 #14 全绿）、`b8a7aaa`（概览通过率分母修复；全量测试 231 项）、`163bec8`（A2 单次运行 JSON/Markdown 报告导出；全量测试 239 项 + 浏览器实测）、`0efbd49`、`669a555`、`221d3d0`、`363901d`、`8ea7e25`、`7ad5772`、`f0e9613`（PR #4–#7 与文档收尾；基线 253 项）、`8c23ced`、`6c513f6`（新 UI PR 合并 + 小修；全量 253 项 + 浏览器走查）、`1349af5`（OpenAPI 收尾；全量 253 项 + `/api-docs` 脚本核对与真实数据走查）、`bb4c6d1`、`dfed8ad`、`b2607d1`、`8525a8b`（PR #9 M2 OpenAPI/AI4SE/文档；全量 253 项 + `/api-docs` 41 schemas / 0 字段缺描述）。
- **待补**：最终演示彩排；GitHub Actions 最近一次运行结果已确认（PR #3 head `d7c6bc4` 4 项 success）。

---

## 5. Delivery（交付）—— 进行中

- **目标**：按 Assignment B 提交：源码（含 AI4SE 证据文件）与文档（英文报告 PDF、英文 slides PDF）分两个文件夹打成一个 ZIP；准备 2026-12-30 的 20 分钟英文答辩与 Q&A。
- **已做**：
  - AI4SE 归档：`inputs/`（需求/设计输入）、`commits/`（每个 commit 的 `git show` 存档 + 索引）、本五阶段索引；`scripts/export_ai4se_commits.py` 可重复生成。
  - 本机环境验证：前端（5174）、后端（8080）、PostgreSQL / Neo4j / ActiveMQ 容器启动，`/actuator/health` 为 `UP`，`/api-docs` 与 Swagger UI 返回 200。
  - `main` 文档与代码状态核对：README「当前状态」刷新；合并 M2、M4 并推送 `origin/main`。
  - M3 合入：审阅并合并 PR #3（`87ed5d0`），合并后全量测试 207 项全绿，`docs/ai4se/m3.md` 回填 commit hash 并追加审阅/合并记录，`docs/README.md`、`docs/orchestration.md`、`README.md` 同步。
  - A1 断言执行器（`f50a708`）与 A3 覆盖页接入（`7555bd3`）：全量测试 220 项全绿；修复 hive-jdbc 导致的启动失败（`b440752`）；真实运行验证 24 条断言全部 PASS、覆盖页与 Mermaid 导出在浏览器实测通过。
  - 环境可复现性修复（`a24f34b`）：compose 统一管理 postgres / neo4j / activemq / spark，`bootstrap_demo.ps1` 一键装载；真实运行 #13 三引擎全 LIVE 全绿（33/33 PASS、24/24 断言 PASS、Gate PASS）。
  - P0 可扩展性（`dc840f2`、`ac05d89`、`1efad3c`、`bb75b15` + 文档收尾）：引擎配置化与通用 JDBC、`tables` 进 `suite.yaml`、通用 `check_pack.py`/`make_golden.py`/`packs/_template/`、通用 loader + `bootstrap.yaml`、页面一键装载与原生对话框；全量测试 230 项全绿；真实运行 #14 三引擎全 LIVE 全绿（33/33 PASS、24/24 断言 PASS、Gate PASS score 100）；扩展步骤见 `docs/extending.md`。原生对话框选中/取消路径待用户桌面手动确认。
  - A2 报告导出（`163bec8`）：`ReportRenderer` SPI + JSON / Markdown 渲染器、`ReportService`（聚合 + `report` 表快照 upsert）、`ReportController`（`GET /api/reports/{runId}?format=json|md`）、前端运行抽屉与证据页导出按钮；全量测试 239 项全绿；运行 #14 / #12 / #9 接口实测与浏览器下载实测通过；契约写入 `docs/contracts.md` §9.8，手动验收清单写入 `docs/test-flow.md`（已加入 `docs/README.md` 索引）。
  - 新 UI 合入（`8c23ced` + 合并提交 `6c513f6`）：审阅并合并 `codex/report-ui-local`，前端升级为 8 页新 UI（测试报告 / 运行记录 / 结果对比 / 覆盖分析 / 质量检查 / 问题跟踪 / 数据管理 / 完整关系图），后端新增只读分页端点 `GET /api/runs/{id}/cases/{caseId}/rows`；合并时顺手修 `History.jsx` 空态、缺参/类型错 400、`rows` OpenAPI 注解、M3 示例与 `m3.md` 回填、`contracts.md` §9.6 页面名、CI 加 `npm test`；全量测试 253 项全绿，浏览器走查 8 页 0 console error。
  - OpenAPI 收尾（`1349af5`）：M1 负责的 9 个 controller（21 个端点）与 `DraftController`（2 个 `query-draft` 端点）补齐 `@Tag`/`@Operation`/`@Parameter`/成功与错误响应示例；M1 DTO 与 M3 遗留的 6 个 DTO 补 `@Schema`；`rows` 的 409 补示例；全部 `@Content` 统一 `application/json`（报告 JSON/Markdown 与草稿 ZIP 保留各自 mediaType）；`docs/contracts.md` §7 标注 `/api/datasets/*` v1 不实现、补 `GET /api` 与 `query-draft` 行、错误模型改为 `ErrorResponse` 实际形状 + `ErrorCode` 7 个错误码（删 `EXECUTOR_TIMEOUT`/`504`）。实测 `/api-docs` 31 paths / 36 operations / 41 schemas，36 个操作均有 tag/summary/description、参数说明、2xx schema 与示例、真实错误码的 `ErrorResponse` 示例；`/swagger-ui.html` 200；真实运行 #15 走查全部端点返回与注解一致；全量 `mvn test` **253 tests，0 failures / 0 errors / 0 skipped**（2026-12-24 15:14，Docker 可用）。M2 的 23 个字段 `@Schema` 已由 PR #9（`bb4c6d1`，合并 `8525a8b`）补齐，合并后 `/api-docs` 41 schemas **0 个字段缺 description**。
  - M2 交付合入（PR #9，`8525a8b`）：`RunResultView`/`CaseDiff`/`AssertionResultView` 23 个字段 `@Schema`（`bb4c6d1`）、`m2.md` 五阶段记录（`dfed8ad`）、4 个模块文档同步（`b2607d1`）；合并态全量 `mvn test` 253 项全绿（2026-12-26 15:09:40），`validate_pack.py` OK，`/api-docs` 31/36/41 且 0 个字段缺描述，运行 #15 的 `results`/`assertions`/`diff` 返回与注解一致。审阅意见见仓库外 `PR-M2-审阅意见-20261226.md`。
  - A5 Gate 策略文件加载（`5906086`，2026-12-27）：全量 `mvn -B -f backend/pom.xml test` **275 tests，0 failures / 0 errors / 0 skipped**（253 + 22：`GatePolicyLoaderTest` 10、`GateEvaluatorTest` 20、`GateServiceTest` 3）；重新打包并重启后端（`/actuator/health` UP），`POST /api/gates/evaluate {"runId":17}` → `PASS`、score 100、51/51、24/24，`policy.source = packs/movie-dw/gate.yaml`、`requireAllPass = true`、`exitCodes = {PASS:0, WARN:0, BLOCK:1}`；`GET /api/gates/17` 返回同一快照。
  - pack 补齐与测试解耦（`fd0164e`、`cfc7499`，2026-12-26）：`validate_pack.py` → 17 cases / 51 implementations（17/17/17）/ 19 golden / 10 recorded / 0 dev / 24 rules；全量 `mvn test` 253 项全绿；`PostgresSampleIT` + `AssertionSampleIT` 44 项、`Neo4jSampleIT` 17 项通过；run #17 全 LIVE：51/51 PASS、24/24 断言 PASS、Gate PASS 100、77.08 s。
- **待办清单**：
  - [x] M3 合入（JMS 编排 + Hive 10 条查询 + 10 个 recorded fixture），全量测试 207 项通过
  - [x] 跑一次真实端到端运行（三引擎全 LIVE，运行 #13 / #14：33/33 PASS、24/24 断言 PASS、Gate PASS）
  - [x] M1 剩余实现之一：24 条断言的通用执行器（`f50a708`，`movie_dw_sample` 上 24 条 PASS）
  - [x] 覆盖与影响页接入真实 `/api/lineage/*`（`7555bd3`）
  - [x] M1 负责部分的 OpenAPI 收尾（`1349af5`：31 paths / 36 operations / 41 schemas，全量测试 253 项）
  - [x] 收集组员三块交付（M2：3 个 DTO `@Schema` + `m2.md` + 文档 → PR #9 / `8525a8b`；M3/M4 文档补充 → PR #6/#7）并审阅合并
  - [x] M1 剩余实现：报告导出（JSON + Markdown，A2，`163bec8`，全量测试 239 项、接口与浏览器实测通过）
  - [x] `GateService` 读 `gate.yaml`（A5，`5906086`：`GatePolicyLoader` + 策略开关生效 + 快照 `source` / `exitCodes`；全量测试 275 项，run #17 门禁重评 PASS）
  - [x] 修正 Neo4j 现场数据源：`datatrust-neo4j` 改为 compose 管理的抽样图（94,790 节点 / 141,163 关系），真实运行 #13/#14 的 12 条 Neo4j 查询全部 PASS
  - [ ] 英文报告 PDF（7 部分按顺序）：成员信息、功能清单、用户手册 + 截图 + 部署配置、架构、亮点、AI4SE 记录、其他技术细节
  - [ ] 英文 slides PDF（首页含项目名 + 成员全名 + 学号；20 分钟覆盖 a–g）
  - [x] 存档只收代码逻辑相关提交（`fd0164e`、`cfc7499`、`5906086` 已补入）；报告 / slides 等交付文档提交不再生成 commit 存档
  - [ ] 最终交付提交（文档、报告、slides、存档刷新）在打包前完成；存档只引用代码逻辑提交
  - [ ] ZIP 打包：`source/`（源码 + `docs/ai4se/` 日志 + `commits/` 存档）与 `documents/`（report PDF、slides PDF）分开
- **证据路径**：`docs/ai4se/`、`docs/runbook.md`、`README.md`、`docs/tasks/`、`packs/movie-dw/`。
- **Git commit**：待最终交付提交（提交后在此补上哈希）。
