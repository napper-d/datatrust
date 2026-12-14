# 开工说明（W1 目录发布）

> 发布：2026-12-10 ｜ 最后更新：2026-12-14 ｜ tag：`w1-kickoff` ｜ 负责人：M1
> 收件人：M2、M3、M4
> 目的：让三个人**不看历史聊天记录**也能独立开工。
>
> **2026-12-14 变更摘要**：迁移到 V5；组装层已交付 `CasePlanner` / `CaseRunner` / `ResultRecorder`
> （见 [share.md](share.md) §3），编排和比较的起点不再是空骨架；测试数从 1 个变成 87 个；
> 验收数据口径改为**抽样库**，不再是空库。开工前请以本文件 + [share.md](share.md) 为准。

## 1. 现在有什么

| 产出 | 位置 | 状态 |
|---|---|---|
| 仓库 + 首提交 + tag | `datatrust/`，`git tag w1-kickoff` | ✅ |
| 元数据迁移 V1–V5 | `backend/src/main/resources/db/migration/` | ✅ |
| 14 张表实体 + Repository | `backend/src/main/java/.../{catalog,suite,assertion,issue,gate,lineage,observation,report}/` | ✅ |
| 三个深度块端口 | `compare/ComparisonEngine.java`、`suite/RunOrchestrator.java`、`lineage/LineageService.java` | ✅ 冻结 |
| 契约 v1.1 | [`contracts.md`](contracts.md) | ✅ 冻结（v1.0 起，v1.1 仅加法） |
| 17 条契约 / 33 个实现 | `packs/movie-dw/suite.yaml` | ✅ |
| 真实 golden（19 个） | `packs/movie-dw/golden/` | ✅ 来自 ETL bench |
| 测试替身 | `backend/src/test/java/.../testsupport/FakeQueryExecutor.java` | ✅ |
| Hive/Spark 环境 | `docker/docker-compose.yml`（`--profile hive`） | ✅ 单机 Spark 3.5.1，已冒烟通过 |
| 任务卡 | [`tasks/m1.md`](tasks/m1.md)、[`tasks/m2.md`](tasks/m2.md)、[`tasks/m3.md`](tasks/m3.md)、[`tasks/m4.md`](tasks/m4.md) | ✅ |
| 单用例执行链 | `suite/CasePlanner`、`CaseRunner`、`ResultRecorder`（见 [share.md](share.md) §3.3） | ✅ 已交付 |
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
mvn -B -f backend/pom.xml test          # 期望：BUILD SUCCESS，87 tests / 0 failures（需 Docker）
cd frontend && npm ci && npm run build   # 期望：built in ...
curl http://localhost:8080/actuator/health
curl http://localhost:8080/api/packs     # 期望：能看到 movie-dw，以及还缺哪些文件
```

**测试数会继续涨**，以 `mvn test` 的输出为准；上面是 2026-12-14 的基线，不是上限。

### 数据从哪来

| 库 | 内容 | 用途 |
|---|---|---|
| `movie_dw` | 全量（product 253,059 / review 1,916,021） | **只能展示**，不要拿来跑验收 |
| `movie_dw_sample` | 抽样（product 10,228 / review 63,740） | **验收运行必须连它** |

原因：19 份 golden 全部是 `20261202-sample`，从 `sample.sqlite` 生成。golden 和数据必须同源，
否则计数类查询（B01 的 `entity_count` 等）会全部误报不一致。

`movie_dw_sample` 已经有人建好了装载脚本，一条命令（见 [`runbook.md`](runbook.md) §2.1）：

```bash
python scripts/load_sample_pg.py --sqlite "../数据存储与管理/final/data/sample.sqlite"
```

脚本会建库、建表、装 10 张基础表、重算 3 张派生表（B02/B08/B11 要用），并逐表核对行数。

**没有数据也能开发**：比较引擎和编排都可以先用
golden + `FakeQueryExecutor` 跑通，不需要等数据。查询文件缺失时运行会把该实现记成 `ERROR`，
不会伪造 PASS——所以缺文件不会被误认为通过。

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
4. `movie_dw_sample` 已装好（`scripts/load_sample_pg.py`，B01/B02/B08/B11 已与 golden 逐行对上），
   直接写 B01/B02 的 PG 查询。

**第一周交付**：`ComparisonEngine` 实现 + 25 个单测绿 + B01 在 PG 上返回 120 行。

### M3

1. 读 [`tasks/m3.md`](tasks/m3.md) 与 `RunOrchestrator`。
2. **不要自己执行查询**：单用例的「组装 → 执行 → 对齐 → 比较 → 落库」已由 `CaseRunner` 交付，
   你只写遍历、并发/重试、进度和收尾（见 [share.md](share.md) §3.3）。
3. 先用 `FakeQueryExecutor` 把状态机跑通：`PENDING → RUNNING → SUCCESS/FAILED/CANCELLED`。
4. 补幂等、部分失败、取消、死信、进度五个场景的测试。
5. 再做 `recorded/` 回放执行器与 Hive 查询文件。

**第一周交付**：编排能在 Fake 上跑完一次 17 条用例的运行，进度单调递增，取消 5 秒内生效。

### M4

1. 读 [`tasks/m4.md`](tasks/m4.md) 与 `LineageService`（接口已存在，你交付实现）。
2. 先定图模型：`CONTRACT / IMPL / RUN / DIFF / FINDING / GATE / TABLE` 七类节点；
   `lineage_node` / `lineage_edge` 两张表已经在 V1 里建好。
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
