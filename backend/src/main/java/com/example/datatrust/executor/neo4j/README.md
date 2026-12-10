# executor/neo4j — Neo4j 适配

> Owner：**M4**

## 职责

- Neo4j Driver（Bolt）、只读会话、超时、最大行数。
- 实现 **12 条查询**：B01、B02、B05–B09、B11、B10、S01–S03。
- 图结果归一化：节点、关系、路径 → 表格（列顺序稳定）。
- 结构自省：标签、关系类型、属性键。
- Testcontainers Neo4j 集成测试。

## 关键点

- 图查询结果中的 `List` / `Map` 需要稳定序列化，否则哈希不稳定。
- S01 的 `genres` / `directors` / `cast` 输出紧凑 JSON 字符串，顺序必须与 golden 一致。
- B09 的配对固定 `person1_id < person2_id`，排除自配对。
- 只读：禁止 `CREATE` / `MERGE` / `DELETE` / `SET`。

## 第一周

- D1：Testcontainers + Cypher executor。
- D2：图结果归一化 + B01/B02/B09。
- D3–D4：S01 + UI 骨架 + 差异页原型。
- D5：与 M1 联调 + `docs/engine-neo4j.md` 初稿。

## DoD

- 12 条查询与 golden 一致。
- 图结果归一化有单元测试。
- 集成测试在 CI 可跑。
- 血缘查询可被 `lineage` 复用。

## 相关

- [契约](../../../../../../../../../docs/contracts.md)
- [lineage](../../lineage/README.md)
