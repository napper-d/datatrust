# 血缘与影响分析 · M4

- `LineageServiceImpl` 从平台 PostgreSQL 读取导入快照、最近结果、问题和 Gate，按请求组装测试证据图。查看覆盖与影响无需连接 Neo4j。
- 表节点来自各用例 `suite.yaml` 的 `tables`（P0 起不再有 `MovieTables` 硬编码）；引擎列来自套件的 `implementations`。
- LineageGraph 负责下游 BFS、深度截断、去重与 Mermaid 输出。
- `GET /api/lineage/coverage/{suiteId}` 和 `GET /api/lineage/mermaid/{suiteId}` 使用指定套件，分别返回覆盖矩阵和 Mermaid 纯文本。
- `GET /api/lineage/{nodeId}/impact?maxDepth=6` 对表、契约、实现使用最新套件。对 `run:7:42`、`diff:42` 或 `finding:9` 这样的键按结果 ID 追溯历史，避免复测通过后丢失原门禁证据。

节点、边和限制见[血缘说明](../../../../../../../../docs/lineage.md)。模块测试使用临时 PostgreSQL，执行 `mvn -f backend/pom.xml "-Dtest=Lineage*Test" test`。
