# lineage — 血缘与影响分析

> Owner：**M4**

## 职责

- `LineageNode` / `LineageEdge`：数据集、表、字段、查询、报告之间的关系。
- 影响分析：给定节点，向下游 BFS，返回受影响的用例、报告、Gate。
- Mermaid 导出（`lineage.mmd`），供文档与 UI 使用。
- 提供 `GET /api/lineage/{nodeId}/impact`。

## 图模型

```text
dataset ──contains──▶ table ──column──▶ column
   │                     │
   └──usedBy──▶ queryCase ──produces──▶ testResult ──feeds──▶ report
```

- 节点唯一键：`(kind, name)`。
- 边唯一键：`(from_id, to_id, kind)`。
- 只读展示，不在 UI 中编辑图。

## 不做

- 完整元数据目录。
- 复杂图可视化（先用 Mermaid + 简单 SVG）。
- 自动推断所有字段级血缘（先覆盖关键表与查询）。

## 第一周

- D3–D4：节点/边模型 + Mermaid 导出。
- D5：与 Neo4j 查询联调。

## DoD

- 能回答“改这张表会影响哪些用例/报告”。
- Mermaid 图可在报告中渲染。
- 影响分析有单元测试。

## 相关

- [Neo4j 适配](../executor/neo4j/README.md)
- [架构](../../../../../../../../docs/architecture.md)
