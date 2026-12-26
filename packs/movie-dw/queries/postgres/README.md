# queries/postgres — PostgreSQL 查询实现

[套件](../../suite.yaml) 为 PostgreSQL 分配 17 条查询（B01–B14、S01–S03 全部契约）。平台按 [postgres.yaml](../../engines/postgres.yaml) 的 `type: JDBC` 配置调用[通用 JDBC 执行器](../../../../backend/src/main/java/com/example/datatrust/executor/jdbc/JdbcQueryExecutor.java)。验收库 `movie_dw_sample` 与 `20261202-sample` golden 同源。

## 文件

| 文件 | 用例 | 说明 |
|---|---|---|
| `B01.sql` | 年度电影数 | 按年份分组，包含起止年份 |
| `B02.sql` | 年度评论量与均分 | 过滤 `v8_class='movie'` |
| `B03.sql` | 月度/季度评论量 | `granularity` 支持 `month` / `quarter` |
| `B04.sql` | 周几评论量 | 固定 7 行 |
| `B05.sql` | 片名检索与版本数 | 标题大小写不敏感 |
| `B06.sql` | 导演作品数 | `strict` 口径 |
| `B07.sql` | 演员参演/主演作品数 | `ordering` 数字判断 |
| `B08.sql` | 类型电影数 | 按 entity 去重 |
| `B09.sql` | 演员—演员合作 TopN | 按最低合作次数预筛演员，再自连接 |
| `B10.sql` | 导演—演员合作 TopN | 排序按 `person_id` 的 `COLLATE "C"` |
| `B11.sql` | 高分电影 TopN | 均分保留 3 位 |
| `B12.sql` | 类型 + 年代统计 | 左连接 |
| `B13.sql` | 非电影数据量 | 全表分组 |
| `B14.sql` | 系列溯源 | 多实体排序（旧汇总契约，9 个标量列） |
| `S01.sql` | 实体全景 | `genres` / `directors` / `cast` 聚合为紧凑 JSON 字符串 |
| `S02.sql` | 类型内演员组合 | 先按作品计评论，再按演员对汇总 |
| `S03.sql` | 正面评价占比 | `genre_id` 可空过滤 |

## 验收

各查询以对应 golden 的列和行值为准。B14 还使用 [B14.series.json](../../golden/B14.series.json) 核对多实体汇总。跨引擎对照用于定位差异。[24 项质量规则](../../rules.yaml)在抽样库执行冒烟测试。运行命令见 [PostgreSQL 引擎说明](../../../../docs/engine-postgres.md)。

## 约定

- 命名参数：`:year_from`、`:limit`，与 `suite.yaml` 的 `params` 同名。
- 文件头注释：用例、owner、golden 路径、已知限制。
- 结果列顺序必须与 `suite.yaml` 的 `output` 一致。
- 保留原始值，交由比较器归一化。
- 查询以只读事务执行，复杂中间结果使用 CTE。
- `strict=true` 时人物关系使用 `imdb` 或 `imdb,page` 来源，B08 统计有 IMDb 来源的影片。

## 参考

- 语义参考 SQL：ETL 项目 `bench/catalog/reference/<CASE>.sql`（只读，不复制）
- golden：[`../../golden/`](../../golden/)
- 数据导入：[`../../../../docs/runbook.md`](../../../../docs/runbook.md) §2.1
