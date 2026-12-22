# executor/jdbc — 通用 JDBC 适配

> Owner：**M1** ｜ 2026-12-22（P0）

## 职责

- `JdbcConnections`：按引擎名从 `engine_profile`（`engines/<name>.yaml`）懒创建 Hikari 只读连接池；占位符用 `EnvPlaceholders` 解析；PostgreSQL 连接设置 `SET TRANSACTION READ ONLY` 与 `SET LOCAL statement_timeout`。断言执行器也复用它（`connections.read(engine, ...)`）。
- `JdbcQueryExecutor`：`engineType() = "JDBC"`，服务所有 `type: JDBC` 的引擎。
- `JdbcSchemaIntrospector`：PostgreSQL 元数据自省（表、字段、主键、外键、行数）；其它数据库如需自省，另写 `SchemaIntrospector`。

## 查询语义

- 只接受**单条** `SELECT` / `WITH`（允许前导注释与末尾分号）；多条语句或 DML/DDL 直接报错。
- 命名参数 `:name` 由 `spi/QueryParameters` 解析并绑定（跳过字符串、`--`、`/* */`、`$$`/`$tag$`、`::` 类型转换）；缺失参数统一补 `null`。
- `maxRows` 超限时截断并置 `truncated=true`（多取一行判断是否真的截断）。
- 连接/认证失败与 SQL 错误分别包装为 `QueryExecutionException`。
- 返回 `evidenceSource=LIVE`；不做 NULL / 浮点归一化（交给 `compare`）。

## PostgreSQL 查询实现（M2）

- 11 条查询（B01、B02、B05–B09、B11–B14）的 SQL 在 `packs/movie-dw/queries/postgres/`，24 条规则在 `packs/movie-dw/rules.yaml`（走同一个 `JdbcConnections`）。
- `review` 与 `product` 的关联先过滤 `v8_class='movie'`；`entity_genre` 主键含 `source`，`entity_product` 主键只有 `asin`；`entity.year` 空值率高（61.78%）。
- 验收库是 `movie_dw_sample`（抽样，与 golden 同源），不是全量 `movie_dw`。
- 测试：`PostgresExecutorTest`、`PostgresRulePackTest`（单测）与 `PostgresSampleIT`（真实库，显式运行，需 `POSTGRES_PASSWORD`）。

## 相关

- [契约](../../../../../../../../../docs/contracts.md)
- [扩展指南](../../../../../../../../../docs/extending.md) §1
- [PostgreSQL 引擎说明](../../../../../../../../../docs/engine-postgres.md)
