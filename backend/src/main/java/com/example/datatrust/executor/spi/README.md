# executor/spi — 执行器契约

> Owner：**M1** ｜ 冻结：D2 v0.1，D5 v1.0

## 文件

| 文件 | 作用 |
|---|---|
| `QueryExecutor` | 执行入口：`execute(QueryRequest) → QueryResult` |
| `SchemaIntrospector` | 结构自省：`introspect() → List<TableSchema>` |
| `QueryRequest` | 用例、引擎、语言、正文、参数、超时、行数上限 |
| `QueryResult` | 列、行、耗时、是否截断、证据来源 |
| `EngineType` | `POSTGRES` / `HIVE` / `NEO4J` / `FIXTURE` |
| `EvidenceSource` | `LIVE` / `RECORDED` / `SYNTHETIC`，归一化与校验 |
| `QueryLanguage` | `SQL` / `CYPHER` |
| `QueryExecutionException` | 带 caseId 与 engine 的执行异常 |
| `TableSchema` / `ColumnSchema` | 结构快照 |

## 兼容性规则

- 字段**只增不改**；新增字段必须有默认值。
- 枚举新增值视为兼容；删除或重命名视为破坏性变更。
- 破坏性变更必须写 RFC（`docs/contracts.md`），M1 批准，并通知所有 owner。

## 测试要求

- 每个实现至少覆盖：正常结果、空结果、NULL、超时、行数截断、非法查询。
- 测试使用 Testcontainers 或 fixture，不依赖开发者本机数据库。

## 相关

- [契约文档](../../../../../../../../../docs/contracts.md)
- [executor 总览](../README.md)
