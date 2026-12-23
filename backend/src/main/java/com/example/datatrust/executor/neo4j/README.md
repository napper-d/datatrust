# Neo4j 执行器 · M4

- `Neo4jConnections` 按引擎名解析 `engine_profile` 中的连接配置，懒加载并缓存 Driver。
- `Neo4jQueryExecutor` 实现 `QueryExecutor`。`explain()` 仅检查只读计划，`execute()` 在检查通过后执行并回滚，按请求限制超时和行数。
- GraphNormalizer 将图对象和嵌套值序列化为稳定的表格单元格，保留数据库列序与行序。
- `Neo4jSchemaIntrospector` 将节点标签和关系类型映射为 `TableSchema`，保留属性类型与可空性。
- 在仓库根目录运行 `mvn -B -f backend/pom.xml "-Dtest=Neo4j*Test,GraphNormalizerTest" test`。使用抽样 CSV 的 `Neo4jSampleIT` 需按下方引擎说明单独启用。

配置、图模型、限制和测试命令见[引擎说明](../../../../../../../../../docs/engine-neo4j.md)。标准答案和结果由 CasePlanner 与 CaseRunner 对接，执行器不写验收表。
