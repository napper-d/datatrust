# queries/neo4j — Cypher 查询实现

> Owner：**M4** ｜ 数量：**17 条**（B01–B14、S01–S03）

## 文件

| 文件 | 用例 | 统计口径 |
|---|---|---|
| [B01](B01.cypher) | 年度作品数 | 按年份区间统计不同 `entity_id`，未限定 `imdb_title_type` |
| [B02](B02.cypher) | 年度评论量与均分 | 取 `v8_class='movie'` 的商品，按评论年份统计，均分仅计有评分的评论 |
| [B03](B03.cypher) | 月度/季度评论量 | `granularity` 支持 `month` / `quarter`，补 0 |
| [B04](B04.cypher) | 周几评论量 | 固定 7 行 |
| [B05](B05.cypher) | 片名检索 | 关键词匹配 `title_key`，返回版本数、商品数和评论量 |
| [B06](B06.cypher) | 导演作品数 | 按人员 ID 或姓名定位导演，沿 `DIRECTED` 统计不同作品 |
| [B07](B07.cypher) | 参演与主演作品数 | 沿 `ACTED_IN` 统计，主演要求 `ordering` 为数字且不超过 5 |
| [B08](B08.cypher) | 各类型作品数 | 按类型统计不同作品，`strict` 启用时仅使用 IMDb 类型关系 |
| [B09](B09.cypher) | 演员合作排名 | 演员 ID 升序配对，按共同作品去重计数，可限定类型 |
| [B10](B10.cypher) | 导演与演员合作排名 | 排除同一人，以不同合作作品数排名 |
| [B11](B11.cypher) | 高分作品排名 | 先过滤评论量与评分，再按未舍入的均分排名，展示三位小数 |
| [B12](B12.cypher) | 类型 + 年代统计 | 类型可选过滤，按年份统计作品、评论与均分 |
| [B13](B13.cypher) | 非电影数据量 | 按 `v8_class` 分组统计商品数与占比 |
| [B14](B14.cypher) | 哈利波特系列溯源 | 旧汇总契约（9 个标量列），`OPTIONAL MATCH` 兼容无影片情况 |
| [S01](S01.cypher) | 实体全景 | 按 `entity_id` 或 `tconst` 查实体，聚合有序类型、导演、演员列表及评论统计 |
| [S02](S02.cypher) | 类型内演员组合 | 先按作品计评论，再按演员对汇总合作作品数和总评论量 |
| [S03](S03.cypher) | 正面评价占比 | 限定作品年份和可选类型，至少 5 条评论，评分 ≥ 4 为正面 |

## 约定

- 参数沿用 YAML 的 snake_case，例如 `$year_from`、`$limit`。可选参数由执行器补 null。
- 执行前用 `EXPLAIN` 验证只读计划。查询可使用 `OPTIONAL MATCH`、子查询和聚合，不得写入数据。
- 返回列顺序与 [suite.yaml](../../suite.yaml) 的 `output` 一致。各实现分别与已有 Golden 比较。
- 列表由查询显式排序，映射键由 `GraphNormalizer` 排序。
- 文件头注释：用例、owner、golden、限制。

## 参考

- 上游 SQL 仅作语义参考，Cypher 需独立实现。
- 按[引擎说明](../../../../docs/engine-neo4j.md#验证)配置抽样 CSV 后，在仓库根目录运行 `mvn -B -f backend/pom.xml "-Dtest=Neo4jSampleIT" test`，检查 17 个用例均执行且无跳过。
- golden：[`../../golden/`](../../golden/)
- 图结果归一化：[`../../../../docs/engine-neo4j.md`](../../../../docs/engine-neo4j.md)
