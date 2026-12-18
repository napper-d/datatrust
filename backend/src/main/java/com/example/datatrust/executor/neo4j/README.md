# Neo4j 执行器 · M4

- Neo4jQueryExecutor 实现 QueryExecutor，处理参数绑定、只读计划检查、事务超时、行数限制与错误包装。
- GraphNormalizer 将图对象和嵌套值序列化为稳定的表格单元格，保留数据库列序与行序。
- Neo4jSchemaIntrospector 将节点和关系属性映射为 TableSchema。

配置、图模型、限制和测试命令见[引擎说明](../../../../../../../../../docs/engine-neo4j.md)。标准答案和结果由 CasePlanner 与 CaseRunner 对接，执行器不写验收表。
