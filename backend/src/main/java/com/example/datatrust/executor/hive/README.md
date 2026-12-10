# executor/hive — Hive / Spark 适配

> Owner：**M3**

## 职责

- Hive JDBC 连接、方言、超时、最大行数。
- 结构自省：库、表、分区、字段。
- 实现 **10 条查询**：B01、B02、B05–B09、B11、B03–B04。
- 演示策略：能连 live 就 live；否则用 `FixtureQueryExecutor` 回放。
- 记录 Hive 限制（启动慢、类型差异、无事务）。

## 关键点

- 现场只承诺 PG + Neo4j；Hive 不承诺现场跑，必须在答辩口径中说明。
- fixture 结果来自 bench 的 `bench/results/`，文件名与用例编号对应。
- 与 PG 的差异（NULL 排序、除法、日期截断）写入 `docs/engine-hive.md`。

## 第一周

- D1：JDBC spike，判断 live 还是 fixture。
- D2：fixture executor + B01/B02。
- D3–D4：B05–B09。
- D5：Docker Compose 骨架 + CI 骨架。

## DoD

- 10 条查询在 Hive 或 fixture 上可执行、可比较。
- fixture 回放可离线运行，CI 不依赖 Hive。
- 限制与未覆盖项写清楚。

## 相关

- [契约](../../../../../../../../../docs/contracts.md)
- [fixture](../fixture/README.md)
