# executor/hive — Hive / Spark 适配

> Owner：**M3**

> 状态（2026-12-23）：已实现 `HiveQueryExecutor`（live JDBC + demoMode=fixture 委托）、
> `HiveSql`（只读校验 + `{name}` 安全渲染）、`HiveSchemaIntrospector`。
> 10 条 SQL 已交付、真实 Spark 3.5.10 录制 10 个 recorded fixture 并 10/10 golden match。
> 2026-12-22 用 Docker compose 的 `datatrust-spark`（Spark 3.5.1 Thrift Server）+ sample 装载后，
> 真实运行 #13 的 **10 条 Hive 查询全部 `LIVE` / `PASS`**；2026-12-18 也用本机 PySpark
> `HiveThriftServer2` 验证过 B01（`LIVE`、120 行）；`HiveSchemaIntrospector` 连真实 Hive 列出 10 张表。
> Hive JDBC 从 4.0.1 换为 3.1.3 standalone（4.0.1 的 StAX service 条目失效，Hibernate 起不来）。
> 详细实测边界、未验证清单见 [`docs/engine-hive.md`](../../../../../../../../../docs/engine-hive.md) §4/§9。

## 职责

- Hive JDBC 连接、方言、超时、最大行数。
- 结构自省：库、表、分区、字段。
- 实现 **10 条查询**：B01、B02、B05–B09、B11、B03–B04。
- 演示策略：**live 优先**（`docker compose --profile hive up -d spark`）；离线时用 `FixtureQueryExecutor` 回放 `recorded/`。
- 记录 Hive 限制（类型差异、无事务、启动耗时）。

## 关键点

- 单机 Spark 3.5.1 已验证：`jdbc:hive2://localhost:10000`，`local[4]`，driver 2g，空闲约 800 MiB。
- 本项目验证查询语义，不需要集群；分片/分桶只影响性能。
- `fixtures/recorded/` 只存真实执行录下的结果；`fixtures/dev/` 只给开发用，不能进验收运行。
- 与 PG 的差异（NULL 排序、除法、日期截断）写入 `docs/engine-hive.md`。

## 第一周

- D1：JDBC spike，确认连上 `localhost:10000`。
- D2：fixture executor + B01/B02。
- D3–D4：B05–B09。
- D5：Docker Compose 骨架 + CI 骨架。

## DoD

- 10 条查询在 live Spark 或 `recorded/` 回放上可执行、可比较。
- fixture 回放可离线运行，CI 不依赖 Hive。
- 限制与未覆盖项写清楚。

## 相关

- [契约](../../../../../../../../../docs/contracts.md)
- [fixture](../fixture/README.md)
