# PostgreSQL 引擎说明

PostgreSQL 使用 [postgres.yaml](../packs/movie-dw/engines/postgres.yaml) 中的 `type: JDBC` 配置。P0 起，[JdbcConnections](../backend/src/main/java/com/example/datatrust/executor/jdbc/JdbcConnections.java) 管理连接，[JdbcQueryExecutor](../backend/src/main/java/com/example/datatrust/executor/jdbc/JdbcQueryExecutor.java) 执行查询，[JdbcSchemaIntrospector](../backend/src/main/java/com/example/datatrust/executor/jdbc/JdbcSchemaIntrospector.java) 读取表结构。

## 连接

- 验收库 `movie_dw_sample` 以只读方式访问，与 `20261202-sample` golden 同源。11 条查询分别以对应 golden 为验收标准，跨引擎对照用于诊断。全量库 `movie_dw` 用于展示。
- 元数据库：`datatrust`（可写，Flyway 管理）
- 驱动：`org.postgresql:postgresql`
- 连接串示例：`jdbc:postgresql://localhost:5432/movie_dw_sample`；连接配置来自 `packs/movie-dw/engines/postgres.yaml`（`type: JDBC`，`JdbcConnections` 按 `engine_profile` 懒创建只读连接池，并设置 `SET TRANSACTION READ ONLY` 与 `SET LOCAL statement_timeout`）。
- 数据库密码：`engines/postgres.yaml` 的 `password: ${POSTGRES_PASSWORD}` 占位符；优先取后端进程环境变量 `POSTGRES_PASSWORD`，未设置时回退到 `application.yml` 的 `datatrust.target.postgres-password`。修改配置后重启后端。
- 团队独立建库见[运行手册](runbook.md) §2.1。装载脚本（`scripts/loaders/pg_load.py` / `scripts/load_sample_pg.py`，建表 SQL 在 `packs/movie-dw/bootstrap/schema.sql`）会重建目标库，请勿对已有 Amazon Movies 库执行。

### 只读验收默认抽样库

已有样本时，从仓库根目录启动原容器并运行以下命令。

```powershell
docker start datatrust-postgres
# 通过终端环境变量 POSTGRES_PASSWORD 提供密码。
mvn -f backend/pom.xml "-Dtest=PostgresSampleIT" test
```

测试先核对当前库为 `movie_dw_sample`、schema 为 `public`，检查 10 张基础表、3 张派生表及主键。随后按 `suite.yaml` 的 PostgreSQL 分配，用 CasePlanner 装配实际 SQL 与参数。每条查询均检查列名、列顺序、截断标志、多重集及返回行顺序。B14 另用 `golden/B14.series.json` 的 Rocky 参数检查多实体汇总。

需要执行计划时，加上 `"-Dpostgres.explain=true"`。此选项在每次核对通过后额外执行一次只读的 `EXPLAIN (ANALYZE, BUFFERS, TIMING OFF)`，计划与结果哈希见 `backend/target/surefire-reports/TEST-com.example.datatrust.executor.postgres.PostgresSampleIT.xml`。记录的 JDBC 耗时不含这次额外执行。

### 抽样库的 24 项规则冒烟测试

同一条 `PostgresSampleIT` 命令还会从 `packs/movie-dw/rules.yaml` 读取 24 项规则，每项查询一次。测试侧按 `scope=sample` 输出表行数和观测值，空值率分子为 SQL NULL 的行数。测试要求目标表至少有一行。平台运行时由 [AssertionService](../backend/src/main/java/com/example/datatrust/assertion/AssertionService.java) 将断言结果写入 `assertion_result`。

规则 ID 和 7 条外键关系以 Amazon Movies 的 `warehouse/relational/quality/quality_report.example.json` 为准，覆盖上游跨库检查清单中的关系。原样例中的 `PK_entity_product` 和 `range_review_rating` 已分别对齐为 `PK_entity_product_asin` 和 `rating_range`。

严重级别沿用主键 CRITICAL、年份空值率 MEDIUM、评分范围 HIGH。新增外键、零空值率和枚举规则默认设为 HIGH。[GateEvaluator](../backend/src/main/java/com/example/datatrust/gate/GateEvaluator.java) 将 CRITICAL 级别的 FAIL 记为阻断原因，将其他级别的 FAIL 记为警告。

2026-12-17 抽样库实测 24 项均通过。5,000 部电影中有 50 部缺少年份（1%），全量数据的已知年份空值率约为 61.78%。复核空值率时，按对应数据集分别统计总行数和空值数。

## 查询范围（11 条）

B01、B02、B05–B09、B11–B14（共 11 条；B03/B04 按 ETL 契约只做 Hive）。

## 查询口径

- B02、B08、B11 分别使用 `movie_review_year`、`genre_entity_count`、`entity_review_score`。基础表更新后应同步刷新派生统计，避免比较到旧数据。B11 按未舍入均分筛选和排序。
- B06、B07 先精确匹配姓名，全部未命中时才匹配 name_key。同名不同 ID 保留为不同人。主演要求排序字段只含数字且数值不大于 5。
- B06、B07、B09 的严格模式保留来源为 imdb 或 imdb,page 的人物关系。B08 严格模式只统计有 IMDb 来源的影片。B09 按影片自连接演员，用固定 ID 顺序避免重复与自身配对。
- B12 用左连接保留没有评论的实体。B13 的分母包含全部商品。B14 按年份、标题、实体 ID 确定第一部影片，未知年份排在最后。

## PostgreSQL 注意事项

| 主题 | 说明 |
|---|---|
| NULL 排序 | PG 默认 `ASC` 时 NULLS LAST、`DESC` 时 NULLS FIRST；golden 可能依赖显式 `NULLS LAST` |
| 浮点 | `numeric` 与 `float8` 行为不同；均分保留 3 位用 `ROUND(...::numeric, 3)` |
| 整数除法 | 整数相除会截断；比例计算先转 `numeric` |
| 大小写 | B05、B14 使用 `strpos(lower(...), lower(...))` 做字面子串匹配，百分号和下划线无通配含义 |
| 日期 | `review_date` 取年用 `EXTRACT(YEAR FROM ...)`；注意时区 |
| 空值 | 全量库 `entity.year` 空值率约 61.78%，抽样库约 1%，按查询契约处理 NULL |
| 关联 | 评论统计先 `JOIN product` 过滤 `v8_class='movie'` |
| 复合键 | `entity_genre(entity_id, genre_id, source)`；`entity_product(asin)` 单列 |

## 只读与保护

- HikariCP 使用独立连接池，最多 4 个连接。每次读取开启只读事务，完成或异常后均回滚。
- 执行受信任 pack 中的单条 SELECT 或 WITH 查询。分号可出现在语句末尾。通过命名参数绑定用户值。
- 事务内使用 `SET LOCAL statement_timeout` 设置毫秒超时。超时或 SQL 错误统一抛出 `QueryExecutionException`。
- JDBC 最多读取上限加一行，通过额外一行判断 `truncated`。请求未指定超时或行数时使用平台默认值。
- 结构读取使用 `current_schema()`，按声明顺序返回列、类型、可空性和主键。外键关系和行数由规则测试核对。

## 验证

```bash
# 集成测试（需要 Docker）
mvn -f backend/pom.xml test -Dtest=PostgresExecutorTest
```

### 2026-12-17 本机抽样验证（B09 优化前）

以下为最后一轮单次 JDBC 耗时，包含结果读取。12 次查询按契约校验和按行顺序校验均通过，未发生截断。样本来自本机 Amazon Movies 的 SQLite 文件，文件 SHA-256 与 runbook 记录不同，10 张基础表行数和以下查询结果均已核对。

| 用例 | 行数 | 毫秒 |
|---|---:|---:|
| B01 | 120 | 7 |
| B02 | 15 | 7 |
| B05 | 7 | 33 |
| B06 | 1 | 16 |
| B07 | 2 | 13 |
| B08 | 25 | 4 |
| B09 | 20 | 361 |
| B11 | 20 | 4 |
| B12 | 117 | 42 |
| B13 | 7 | 5 |
| B14 | 1 | 15 |
| B14.series | 1 | 14 |

B09 在严格模式下读取 42,894 条演员关系，自连接产生 187,703 条同片配对记录。哈希聚合分 5 批处理，使用 7,264 kB 临时磁盘空间。重复运行时单次耗时有波动，性能对比应采用多次测量。

### B09 优化后

先按来源筛选演员关系，再排除参演次数低于最低合作次数的演员。默认参数下，同片配对从 187,703 条降到 65,024 条。Java 端 7 轮中位耗时从 193.083 ms 降到 141.974 ms。详见[执行计划与多轮测量](evidence/m2-stage6/README.md)。

## 交叉验证

Java 和 Python Bench 分别对照 golden 验收。将 B14 明细按契约汇总并统一使用 Bench 的 `result_hash` 后，11 条查询和 B14.series 共 [12 组、336 行](evidence/m2-stage6/crosscheck.csv)的哈希与逐行结果一致。

## 索引建议

B09 默认参数读取 42,894 条演员关系，覆盖关系表的大部分行。抽样库保留顺序扫描。全量展示库若在窗口排序上耗时较多，可在独立副本评估以 `(person_id, entity_id)` 为键、按严格来源筛选演员的部分索引。非严格模式需要单独评估扫描计划。对比相同参数下的 `EXPLAIN (ANALYZE, BUFFERS)`、排序开销和多轮中位数后再决定是否采用。当前 B09 优化通过 SQL 改写实现。

## 相关

- [查询目录](../packs/movie-dw/queries/postgres/README.md)
- [契约](contracts.md)
- [测试策略](testing.md)
