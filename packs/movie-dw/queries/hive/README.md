# queries/hive — Hive / Spark 查询实现

> Owner：**M3** ｜ 数量：**10 条**

## 文件

| 文件 | 用例 | 说明 |
|---|---|---|
| `B01.sql` | 年度电影数 | 先做 |
| `B02.sql` | 年度评论量与均分 | 电影过滤 |
| `B03.sql` | 月度/季度评论量 | 补 0 逻辑 |
| `B04.sql` | 周几评论量 | 固定 7 行 |
| `B05.sql` | 片名检索与版本数 | 大小写 |
| `B06.sql` | 导演作品数 | `strict` |
| `B07.sql` | 演员参演/主演作品数 | `ordering` |
| `B08.sql` | 类型电影数 | 去重 |
| `B09.sql` | 演员—演员合作 TopN | 最重 |
| `B11.sql` | 高分电影 TopN | 精度 |

## 约定

- 命名参数与 PG 保持一致，便于套件复用。
- Hive 不支持的部分（某些窗口/日期函数）在文件头注明替代方案。
- 结果列顺序与 `suite.yaml` 的 `output` 一致。
- 执行环境：单机 Spark 3.5（`docker compose --profile hive up -d spark`），通过 Spark Thrift Server 的 HiveServer2 协议连接 `localhost:10000`。
- 运行结果可录制到 [`../../fixtures/recorded/`](../../fixtures/README.md)，供离线回放。
- 性能数字标注来源，不与 PG 直接下结论。

## 参考

- 语义参考 SQL：ETL 项目 `bench/catalog/reference/<CASE>.sql`（只读）
- golden：[`../../golden/`](../../golden/)
- 上游结果：ETL 项目 `bench/results/*/`
