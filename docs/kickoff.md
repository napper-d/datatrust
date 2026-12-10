# 开工说明（W1 目录发布）

> 发布：2026-12-10（2026-12-11 更新）｜ tag：`w1-kickoff` ｜ 负责人：M1
> 收件人：M2、M3、M4
> 目的：让三个人**不看历史聊天记录**也能独立开工。

## 1. 现在有什么

| 产出 | 位置 | 状态 |
|---|---|---|
| 仓库 + 首提交 + tag | `datatrust/`，`git tag w1-kickoff` | ✅ |
| 元数据迁移 V1–V4 | `backend/src/main/resources/db/migration/` | ✅ |
| 14 张表实体 + Repository | `backend/src/main/java/.../{catalog,suite,assertion,issue,gate,lineage,observation,report}/` | ✅ |
| 三个深度块端口 | `compare/ComparisonEngine.java`、`suite/RunOrchestrator.java`、`lineage/LineageService.java` | ✅ 冻结 |
| 契约 v1.0 | [`contracts.md`](contracts.md) | ✅ 冻结 |
| 17 条契约 / 33 个实现 | `packs/movie-dw/suite.yaml` | ✅ |
| 真实 golden（19 个） | `packs/movie-dw/golden/` | ✅ 来自 ETL bench |
| 测试替身 | `backend/src/test/java/.../testsupport/FakeQueryExecutor.java` | ✅ |
| Hive/Spark 环境 | `docker/docker-compose.yml`（`--profile hive`） | ✅ 单机 Spark 3.5.1，已冒烟通过 |
| 任务卡 | [`tasks/m2.md`](tasks/m2.md)、[`tasks/m3.md`](tasks/m3.md)、[`tasks/m4.md`](tasks/m4.md) | ✅ |
| 运行手册 | [`runbook.md`](runbook.md) | ✅ |
| CI | `.github/workflows/ci.yml` | ✅ 本地等价命令通过 |

## 2. 第一次跑起来（30 分钟）

```bash
git clone <repo> && cd datatrust
docker compose -f docker/docker-compose.yml up -d postgres neo4j activemq

# 需要跑 Hive 查询时（M3）：单机 Spark + HiveServer2，端口 10000
docker compose -f docker/docker-compose.yml --profile hive up -d spark

# 后端（默认内嵌 broker，可省略环境变量）
mvn -f backend/pom.xml spring-boot:run

# 前端（另开终端）
cd frontend && npm install && npm run dev
```

验收：

```bash
mvn -B -f backend/pom.xml test          # 期望：BUILD SUCCESS，1 个上下文测试通过
cd frontend && npm ci && npm run build   # 期望：built in ...
curl http://localhost:8080/actuator/health
```

目标库 `movie_dw` 当前是**空库**，数据导入归 M2（见 [`runbook.md`](runbook.md) §2.1）。
没有数据也能开发：比较引擎和编排都可以先用 golden + `FakeQueryExecutor` 跑通，不需要先导入数据。

## 3. 分支与提交

```text
main                     保护分支，始终可构建
├─ feat/m2-compare       PostgreSQL、比较引擎
├─ feat/m3-orchestration Hive/Spark、JMS 编排、Docker/CI
└─ feat/m4-lineage       Neo4j、血缘与影响分析
```

- 从 `main` 拉分支；每个 PR < 400 行；合并前 rebase。
- Conventional Commits，例如 `feat(compare): treat -0.0 as 0.0`。
- 契约文件（`docs/contracts.md`、`suite.yaml`、端口接口）改动必须先发消息，不能直接改。

## 4. 各自的第一件事

### M2

1. 读 [`tasks/m2.md`](tasks/m2.md) 与 `ComparisonEngine`。
2. 先写比较引擎单测（NULL、`-0.0`、浮点容差、行序、重复行），再写实现。
3. 用 `golden/B01.json` + `FakeQueryExecutor` 构造的“三份相同结果”跑通“三引擎一致”路径。
4. 再做 `movie_dw` 导入脚本与 B01/B02 的 PG 查询。

**第一周交付**：`ComparisonEngine` 实现 + 25 个单测绿 + B01 在 PG 上返回 120 行。

### M3

1. 读 [`tasks/m3.md`](tasks/m3.md) 与 `RunOrchestrator`。
2. 先用 `FakeQueryExecutor` 把状态机跑通：`PENDING → RUNNING → SUCCESS/FAILED/CANCELLED`。
3. 补幂等、部分失败、取消、死信、进度五个场景的测试。
4. 再做 `recorded/` 回放执行器与 Hive 查询文件。

**第一周交付**：编排能在 Fake 上跑完一次 17 条用例的运行，进度单调递增，取消 5 秒内生效。

### M4

1. 读 [`tasks/m4.md`](tasks/m4.md) 与 `LineageService`。
2. 先定图模型：`CONTRACT / IMPL / RUN / DIFF / FINDING / GATE / TABLE` 七类节点。
3. 用内存图实现 `coverage()` 与 `impact()`，再换 Neo4j。
4. 覆盖矩阵先覆盖 B01/B02/B05/B09，再扩到全部。

**第一周交付**：`coverage(suiteId)` 返回 17×3 矩阵；`impact("contract:B05")` 能列出下游差异与发现；`toMermaid()` 可渲染。

## 5. 节奏

| 时间 | 事项 | 产出 |
|---|---|---|
| 每周一、四 21:00 | 站会（15 分钟） | 昨天 / 今天 / 阻塞 |
| 每周三、六 | 集成 | `main` 可构建，CI 绿 |
| W2 末 | 全量联调 | 17 条用例、33 个实现可跑 |
| W3 中 | 彩排 | 6 页无 mock，报告可导出 |
| 2026-12-30 | 答辩 | 20 分钟英文 + Q&A |

## 6. 需要确认的事

| # | 事项 | 当前默认 | 需要谁确认 |
|---|---|---|---|
| 1 | 实现数量 | 33（严格按 ETL 契约，B03/B04 只做 Hive） | 已定 |
| 2 | 问题状态机 | 4 态：OPEN / FIXING / CLOSED / ACCEPTED（已定） | — |
| 3 | Gate WARN 只用于已接受豁免 | 是 | 全员 |
| 4 | Hive 环境 | 单机 Spark 3.5.1（compose `--profile hive`），已验证；M3 维护 SQL/装载 | 已定 |
| 5 | 每周投入时长 | 待填 | 各自 |

## 7. 遇到问题时

- 契约不清楚：先看 [`contracts.md`](contracts.md)，再在群里问 M1。
- 引擎差异：找对应 owner（PG→M2、Hive→M3、Neo4j→M4）。
- 构建/CI：先跑本文第 2 节命令，仍失败贴完整日志。
- 不要私自改 golden 或 `suite.yaml` 的参数来“让测试通过”。
