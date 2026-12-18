# queries/neo4j — Cypher 查询实现

> Owner：**M4** ｜ 数量：**12 条**

## 文件

| 文件 | 用例 | 说明 |
|---|---|---|
| `B01.cypher` | 年度电影数 | 按实体去重 |
| `B02.cypher` | 年度评论量与均分 | 电影过滤 |
| `B05.cypher` | 片名检索与版本数 | 聚合 |
| `B06.cypher` | 导演作品数 | `strict` |
| `B07.cypher` | 演员参演/主演作品数 | `ordering` |
| `B08.cypher` | 类型电影数 | 去重 |
| `B09.cypher` | 演员—演员合作 TopN | 最重 |
| `B10.cypher` | 导演—演员合作 TopN | 图特有 |
| `B11.cypher` | 高分电影 TopN | 精度 |
| `S01.cypher` | 实体全景 | 数组转 JSON |
| `S02.cypher` | 类型内演员组合 | 图特有 |
| `S03.cypher` | 正面评价占比 | 图特有 |

## 约定

- 参数沿用 YAML 的 snake_case，例如 `$year_from`、`$limit`。可选参数由执行器补 null。
- 只读：只用 `MATCH` / `RETURN` / `WITH`，禁止写操作。
- 返回列顺序与 `suite.yaml` 的 `output` 一致。
- 列表/映射必须稳定排序，否则哈希不稳定。
- 文件头注释：用例、owner、golden、限制。

## 参考

- 上游 SQL 仅作语义参考，Cypher 需独立实现。
- golden：[`../../golden/`](../../golden/)
- 图结果归一化：[`../../../../docs/engine-neo4j.md`](../../../../docs/engine-neo4j.md)
