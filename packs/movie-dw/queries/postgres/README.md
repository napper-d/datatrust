# queries/postgres — PostgreSQL 查询实现

> Owner：**M2** ｜ 数量：**13 条**

## 文件

| 文件 | 用例 | 说明 |
|---|---|---|
| `B01.sql` | 年度电影数 | 先做；`entity.year` 非空 |
| `B02.sql` | 年度评论量与均分 | 过滤 `v8_class='movie'` |
| `B03.sql` | 月度/季度评论量 | `granularity` 参数；无评论期间补 0 |
| `B04.sql` | 周几评论量 | 固定 7 行；周一=1 |
| `B05.sql` | 片名检索与版本数 | 标题大小写不敏感 |
| `B06.sql` | 导演作品数 | `strict` 口径 |
| `B07.sql` | 演员参演/主演作品数 | `ordering` 数字判断 |
| `B08.sql` | 类型电影数 | 按 entity 去重 |
| `B09.sql` | 演员—演员合作 TopN | 最重的一条 |
| `B11.sql` | 高分电影 TopN | 均分保留 3 位 |
| `B12.sql` | 类型 + 年代统计 | 左连接 |
| `B13.sql` | 非电影数据量 | 全表分组 |
| `B14.sql` | 系列溯源 | 多实体排序 |

## 约定

- 命名参数：`:year_from`、`:limit`，与 `suite.yaml` 的 `params` 同名。
- 文件头注释：用例、owner、golden 路径、已知限制。
- 结果列顺序必须与 `suite.yaml` 的 `output` 一致。
- 不在 SQL 中做展示格式化（保留原始值，交给归一化）。
- 只读：不写临时表，必要时用 CTE。
- `strict=true` 时人物边与类型只取 IMDb 来源，口径见 `docs/engine-postgres.md`。

## 参考

- 语义参考 SQL：ETL 项目 `bench/catalog/reference/<CASE>.sql`（只读，不复制）
- golden：[`../../golden/`](../../golden/)
- 数据导入：[`../../../../docs/runbook.md`](../../../../docs/runbook.md) §2.1
