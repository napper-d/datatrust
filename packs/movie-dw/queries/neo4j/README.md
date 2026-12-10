# queries/neo4j — Cypher 查询实现

> Owner：**M4** ｜ 共 **12 条**

## 文件

| 文件 | 用例 | 说明 |
|---|---|---|
| `B01.cypher` | 年度电影数 | 先做通 |
| `B02.cypher` | 年度评论量与均分 | 电影过滤 |
| `B05.cypher` | 片名检索与版本数 | 聚合 |
| `B06.cypher` | 导演作品数 | `strict` |
| `B07.cypher` | 演员参演/主演作品数 | `ordering` |
| `B08.cypher` | 类型电影数 | 去重 |
| `B09.cypher` | 演员—演员合作 TopN | 最重 |
| `B10.cypher` | 导演—演员合作 TopN | 图特色 |
| `B11.cypher` | 高分电影 TopN | 精度 |
| `S01.cypher` | 实体全景 | 数组 JSON |
| `S02.cypher` | 类型内演员组合 | 图特色 |
| `S03.cypher` | 正面评价占比 | 图特色 |

## 约定

- 参数：`$yearFrom`、`$limit`（与 YAML 中的 snake_case 做映射）。
- 只读：只用 `MATCH` / `RETURN` / `WITH`，禁止写操作。
- 返回列顺序与 `queries.yaml` 的 `output` 一致。
- 列表/映射必须稳定排序，否则哈希不稳定。
- 文件头注释：用例、owner、golden、限制。

## 参考

- 上游参考 SQL 仅作语义参考，Cypher 需独立实现。
- golden：`bench/catalog/golden/<CASE>.json`
