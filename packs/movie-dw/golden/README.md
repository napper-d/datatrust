# golden — 标准答案

> Owner：M1 ｜ 格式：见 [`../../../docs/contracts.md`](../../../docs/contracts.md) §9.4
> 来源：ETL 项目 `bench/catalog/golden`（数据集 `20261202-sample`），由 `scripts/import_golden.py` 转换。
> **不重新录制、不手改数值。** 需要更新时重跑导入脚本，并升级 `goldenVersion`。

## 文件

| 文件 | 用例 | 行数 | 说明 |
|---|---|---:|---|
| `B01.json` | 年度电影数 | 120 | 1900–2028 |
| `B02.json` | 年度评论量与均分 | 15 | |
| `B03.json` | 月度评论量 | 12 | 默认 `granularity=month` |
| `B03.quarter.json` | 季度评论量 | 4 | `variant=quarter` |
| `B04.json` | 周几评论量 | 7 | |
| `B05.json` | 片名检索与版本数 | 7 | `keyword=Harry` |
| `B06.json` | 导演作品数 | 1 | `Alfred Hitchcock` |
| `B07.json` | 演员参演/主演作品数 | 2 | `Charles King`，同名两人 |
| `B08.json` | 类型电影数 | 25 | |
| `B09.json` | 演员—演员合作 TopN | 20 | |
| `B10.json` | 导演—演员合作 TopN | 20 | |
| `B11.json` | 高分电影 TopN | 20 | |
| `B12.json` | 类型 + 年代统计 | 117 | `G_DRAMA` |
| `B13.json` | 非电影数据量 | 7 | |
| `B14.json` | 哈利波特系列溯源 | 1 | `keyword=Harry Potter` |
| `B14.series.json` | 系列溯源变体 | 1 | `variant=series`，`keyword=Rocky` |
| `S01.json` | 实体全景 | 1 | |
| `S02.json` | 类型内演员组合 | 20 | |
| `S03.json` | 正面评价占比 | 20 | |

## 格式

```json
{
  "caseId": "B01",
  "goldenVersion": "20261202-sample",
  "recordedAt": "2026-12-02T00:00:00Z",
  "source": "etl-bench",
  "sourceDb": "data/sample.sqlite",
  "params": { "year_from": 1900, "year_to": 2030 },
  "columns": ["year", "entity_count"],
  "rowCount": 120,
  "rows": [[1900, 1], [1903, 1]]
}
```

- `rows` 是**数组**，顺序与 `columns` 一致；行序不敏感，由比较层做多重集。
- `params` 必须与 `suite.yaml` 中该用例的参数一致；改参数必须同时换 golden。
- `variant` 字段只在同一用例有多个 golden 时出现（B03、B14）。
- `goldenVersion` 记录数据版本；与 `test_result.golden_version` 对齐，便于回答“这条结论基于哪版数据”。

## golden 是什么，不是什么

**是**：项目采用的**口径标准答案**。它由 ETL bench 的 SQLite 参考 SQL 在抽样库上执行得到，再经人工确认。它回答的是“按这套业务口径，正确结果应该长什么样”。

**不是**：物理真理，也不是被测引擎的输出。

因此：

- golden **不需要**由 Hive / PG / Neo4j 产生。用 SQLite 参考实现产生完全合法，因为 SQLite 在这里扮演的是“口径说明书”，不是被测对象。
- golden 也**不能**拿去冒充某个引擎的实际结果。比较的意义在于 `actual(被测引擎) == golden`，两边必须独立产生；否则就是 `golden == golden`，什么也没验证。
- 当某个引擎与 golden 不一致时，先判断是引擎实现偏离了口径，还是 golden 本身的口径需要修订。**改 golden 必须走版本升级，并在运行记录里留痕。**

## 规则

- 浮点值保留原始精度，不在 golden 里预先四舍五入。
- 列顺序必须与查询的 `SELECT` 一致；列名必须与 `output` 一致。
- golden 与查询实现是两份独立证据：实现改错时不能顺手改 golden。
