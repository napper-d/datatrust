# assertion — 24 项数据断言

> Owner：**M1**（执行器）/ **M2**（`rules.yaml` 的 24 项规则）

## 职责

- 规则模型：`RuleType`、`Rule`、`RulePack`、`AssertionResult`。
- 24 项检查：10 项主键唯一、7 项外键孤儿、4 项空值率、3 项值域/枚举。
- 规则从 `packs/movie-dw/rules.yaml` 加载。
- 失败自动生成问题单（交给 `issue`）。
- 导出 `quality_report.json`（交给 `report`）。

## 规则类型

| 类型 | 参数 | 示例 |
|---|---|---|
| `UNIQUENESS` | `columns` | `review.review_id` |
| `FOREIGN_KEY` | `childColumns`, `parentTable`, `parentColumns` | `review.asin → product.asin` |
| `NULL_RATE` | `maxRate` | `entity.year ≤ 0.65` |
| `VALUE_RANGE` | `min`, `max`, `allowed` | `review.rating ∈ [1,5]` |

## 关键点

- 复合主键必须按完整列集合判断：`entity_genre(entity_id, genre_id, source)`。
- `entity_product` 主键只有 `asin`，不要臆造复合键。
- 统计电影评论前先 `JOIN product` 过滤 `v8_class='movie'`。
- 规则只读目标库，不修改数据。

## 第一周

- D4：24 项清单核对（以 ETL `docs/05` 为准）。
- D5：前 6 项实现 + 单元测试。

## DoD

- 24 项全部可运行，结果可导出。
- 失败能自动建问题单并带证据。
- 规则误报/漏报有记录与解释。

## 相关

- [问题台账](../issue/README.md)
- [报告](../report/README.md)
