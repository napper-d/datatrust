# packs/movie-dw — 电影数据集包

> Owner：**M1**（`suite.yaml`、`gate.yaml`）；**M2**（`rules.yaml`、PG 查询）；**M3**（Hive 查询、fixture）；**M4**（Neo4j 查询）。

## 目录

```text
packs/movie-dw/
├─ suite.yaml            套件与 17 条用例
├─ rules.yaml            数据质量规则（24 项的子集 + 导入说明）
├─ gate.yaml             Gate 策略
├─ engines/
│  ├─ postgres.yaml      M2
│  ├─ hive.yaml          M3
│  └─ neo4j.yaml         M4
├─ queries/
│  ├─ postgres/          M2：B01.sql ...
│  ├─ hive/              M3：B01.sql ...
│  └─ neo4j/             M4：B01.cypher ...
└─ fixtures/
   └─ hive/              M3：回放结果
```

## 约定

1. **套件只引用文件**，不内联 SQL/Cypher，避免 YAML 膨胀和合并冲突。
2. 文件命名：`<CASE_ID>.sql` / `<CASE_ID>.cypher`，大小写与 `queries.yaml` 一致。
3. 参数：SQL 用命名参数 `:param`；Cypher 用 `$param`。
4. 每个文件顶部用注释写明：用例、owner、golden、已知限制。
5. 不在 pack 中放凭据；密码用环境变量。

## 状态

| 部分 | 状态 |
|---|---|
| `suite.yaml` 17 条用例 | ✅ 已声明 |
| `engines/*.yaml` | ✅ 示例配置 |
| `rules.yaml` | 🚧 8 条示例，M2 补齐 24 项 |
| `queries/postgres` | ⬜ M2 第一周 |
| `queries/hive` | ⬜ M3 第一周 |
| `queries/neo4j` | ⬜ M4 第一周 |
| `fixtures/hive` | ⬜ M3 第一周 |

## 相关

- [契约](../../docs/contracts.md)
- [查询分配](../../docs/roles.md#6-查询实现分配)
- [上游 bench](D:/000folder/000lessons/数据存储与管理/final/bench/catalog/queries.yaml)
