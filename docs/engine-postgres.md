# PostgreSQL 引擎说明

> Owner：M2 ｜ 更新：2026-12-17 ｜ 状态：执行器、表结构读取和 B01 抽样验证已完成

## 连接

- 团队默认库：`movie_dw_sample`（只读，抽样库；全量 `movie_dw` 只作展示）
- 元数据库：`datatrust`（可写，Flyway 管理）
- 驱动：`org.postgresql:postgresql`
- 连接串示例：`jdbc:postgresql://localhost:5432/movie_dw_sample`
- 数据库密码由后端进程环境变量 `POSTGRES_PASSWORD` 提供。引擎连接池首次执行时创建，修改配置后重启后端。
- 团队独立建库见 `runbook.md` §2.1。装载脚本会重建目标库，请勿对已有 Amazon Movies 库执行。

### 只读验收默认抽样库

从仓库根目录运行。已装载数据时只需启动原容器，不要重复执行建库脚本。

```powershell
docker start datatrust-postgres
# 在已设置 POSTGRES_PASSWORD 的终端中执行。密码不要写进 YAML 或 Git。
mvn -f backend/pom.xml "-Dtest=PostgresSampleIT" test
```

测试读取 `packs/movie-dw/engines/postgres.yaml`，校验当前数据库为 `movie_dw_sample`、schema 为 `public`，检查 10 张基础表、3 张派生表及主键，再从 `public.entity` 查询年度电影数并逐行比较 B01 Golden。

## 查询范围（11 条）

B01、B02、B05–B09、B11–B14（共 11 条；B03/B04 按 ETL 契约只做 Hive）。

## 方言与坑

| 主题 | 说明 |
|---|---|
| NULL 排序 | PG 默认 `ASC` 时 NULLS LAST、`DESC` 时 NULLS FIRST；golden 可能依赖显式 `NULLS LAST` |
| 浮点 | `numeric` 与 `float8` 行为不同；均分保留 3 位用 `ROUND(...::numeric, 3)` |
| 整数除法 | 整数相除会截断；比例计算先转 `numeric` |
| 大小写 | 片名检索用 `LOWER(...) LIKE LOWER(...)` |
| 日期 | `review_date` 取年用 `EXTRACT(YEAR FROM ...)`；注意时区 |
| 空值 | 全量库 `entity.year` 空值率约 61.78%，抽样库约 1%，不要假设年份非空 |
| 关联 | 评论统计先 `JOIN product` 过滤 `v8_class='movie'` |
| 复合键 | `entity_genre(entity_id, genre_id, source)`；`entity_product(asin)` 单列 |

## 只读与保护

- HikariCP 使用独立连接池，最多 4 个连接。每次读取开启只读事务，完成或异常后均回滚。
- 仅支持受信任 pack 中的单条 SELECT 或 WITH 查询。SQL 正文只允许末尾出现分号。通过命名参数绑定用户值。
- 事务内使用 `SET LOCAL statement_timeout` 设置毫秒超时。超时或 SQL 错误统一抛出 `QueryExecutionException`。
- JDBC 最多读取上限加一行，额外一行仅用于判断 `truncated`。请求未指定超时或行数时使用平台默认值。
- 结构读取使用 `current_schema()`，按声明顺序返回列、类型、可空性和主键。现有 TableSchema 接口不包含外键和行数。

## 验证

```bash
# 集成测试（需要 Docker）
mvn -f backend/pom.xml test -Dtest=PostgresExecutorTest
```

## 待办

- [ ] 第一周补全 11 条 SQL 与文件头注释。
- [ ] 记录每条查询的实际耗时与执行计划。
- [ ] 与 bench 的 Python 结果做 B01/B02/B09 交叉验证。
- [ ] 补充索引建议（只记录，不改上游 schema）。

## 相关

- [查询目录](../packs/movie-dw/queries/postgres/README.md)
- [契约](contracts.md)
- [测试策略](testing.md)
