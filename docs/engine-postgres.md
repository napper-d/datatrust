# PostgreSQL 引擎说明

> Owner：M2 ｜ 更新：2026-12-09 ｜ 状态：待第一周填写

## 连接

- 目标库：`movie_dw_sample`（只读，抽样库；全量 `movie_dw` 只作展示）
- 元数据库：`datatrust`（可写，Flyway 管理）
- 驱动：`org.postgresql:postgresql`
- 连接串示例：`jdbc:postgresql://localhost:5432/movie_dw_sample`
- 建库：`python scripts/load_sample_pg.py --sqlite <sample.sqlite>`（见 `runbook.md` §2.1）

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
| 空值 | `entity.year` 空值率约 61.78%，不要用 `NOT NULL` 假设 |
| 关联 | 评论统计先 `JOIN product` 过滤 `v8_class='movie'` |
| 复合键 | `entity_genre(entity_id, genre_id, source)`；`entity_product(asin)` 单列 |

## 只读与保护

- 连接设置 `readOnly=true`。
- `statement_timeout` 与 `QueryRequest.timeoutMs` 对齐。
- 最大行数由平台截断，不在 SQL 里加 `LIMIT` 伪装。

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
