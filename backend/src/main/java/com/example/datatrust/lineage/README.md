# 血缘与影响分析 · M4

- LineageServiceImpl 读取导入快照、最近结果、问题和 Gate，输出覆盖矩阵与证据图。
- 表节点来自各用例 `suite.yaml` 的 `tables`（P0 起不再有 `MovieTables` 硬编码）；引擎列来自套件的 `implementations`。
- LineageGraph 负责下游 BFS、深度截断、去重与 Mermaid 输出。
- GET `/api/lineage/{nodeId}/impact?maxDepth=6` 使用最近创建的套件。

节点、边和限制见[血缘说明](../../../../../../../../docs/lineage.md)。模块测试使用临时 PostgreSQL，执行 `mvn -f backend/pom.xml "-Dtest=Lineage*Test" test`。
