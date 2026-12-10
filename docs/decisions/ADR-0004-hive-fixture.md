# ADR-0004：Hive 采用单机 Spark live + fixture 回放双轨

- 状态：Accepted（2026-12-11 修订）
- 日期：2026-12-09
- 决策者：全员
- 相关：`executor/hive`、`executor/fixture`、`packs/movie-dw/engines/hive.yaml`、`docs/testing.md`

## 背景

ETL 项目使用 Hive/Spark 作为分布式引擎。Java 平台需要在 3 周内演示三引擎对比。
最初担心 Hive 启动慢、环境重、现场不可控。

**2026-12-11 实测修正**：单机 Spark 3.5.1（`local[4]` + 2g driver）在本机 Docker 中约 1 分钟启动，空闲约 800 MiB 内存，HiveServer2 正常提供 `jdbc:hive2://localhost:10000`。本项目只验证查询语义，不需要集群。

## 选项

1. **现场跑 Hive**：最有说服力，但启动与稳定性风险高。
2. **只做 fixture**：稳定，但会被质疑“没有真跑”。
3. **适配器 + fixture 回放，能 live 则 live**：双轨。

## 决策

选 **3**，并在 2026-12-11 调整为 **live 优先**：

- 实现 `HiveQueryExecutor`（JDBC，方言、超时、行数上限）。
- 同时实现 `FixtureQueryExecutor`，回放真实执行录下的结果。
- **演示默认 live**：`docker compose --profile hive up -d spark` 起单机 Spark，后端连 `jdbc:hive2://localhost:10000/movie_dw`。
- 环境不可用时回放 `fixtures/recorded/`。
- 报告中明确标注 `LIVE` / `RECORDED`；Gate 对“仅 RECORDED”记 `WARN`。

## 理由

- 保证演示可控，不被环境拖垮。
- 仍然保留真实适配器与查询实现，不是“假做”。
- fixture 来自真实历史结果，可交叉验证。
- 答辩口径诚实：讲清限制，比强行现场跑更可信。

## 后果

**正面**

- CI 与离线演示稳定。
- Hive 查询逻辑仍会被实现与审查。
- 性能结论不依赖现场环境。

**负面 / 风险**

- 现场不能声称“Hive 实时对比”。
- fixture 可能过期，需要记录数据版本。

**缓解**

- fixture 文件带 `recordedAt`、数据版本、引擎版本。
- 报告与 UI 显示证据来源标签（`LIVE` / `RECORDED`）。
- 若现场 live 成功，作为加分项，不写进硬承诺。

**修订（2026-12-11）**

- 新增 `test_result.evidence_source`（V4），取值 `LIVE` / `RECORDED` / `SYNTHETIC`。
- `SYNTHETIC`（从 golden 复制的 fixture）只用于开发与单测，**不得进入验收运行**；否则等于 golden 与自身比较。
- `warnOnFixtureOnly` 只对 `RECORDED` 生效，不对 `SYNTHETIC` 生效——`SYNTHETIC` 应直接被拒绝。
- **“环境重”需要修正**：本项目只验证查询语义，**单机 Hive 或 Spark local 模式就够**，不需要集群。分片、分桶、广播 join 只影响性能，不影响 33 条查询的结果。
- 因此本 ADR 的选项 3 仍然成立，但“现场 live”的门槛比最初估计低：`SparkSession.enableHiveSupport()` 的 local 模式即可产生 `LIVE` / `RECORDED` 证据。
- **2026-12-11 环境已验证**：`docker/docker-compose.yml` 新增 `spark` 服务（`profiles: ["hive"]`，`apache/spark:3.5.1`，`local[4]`，driver 2g）。冒烟 `CREATE/INSERT/SELECT/DROP` 返回 `rows=3, total=6`，宿主机可连 `127.0.0.1:10000`。演示默认改为 live。

## 未采纳

- 纯现场 Hive：风险不可控。
- 纯 fixture 且不写适配器：功能分与诚信分都受损。
