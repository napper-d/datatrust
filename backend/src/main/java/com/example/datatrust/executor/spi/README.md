# executor/spi — 执行器契约

> Owner：**M1** ｜ 冻结：D2 v0.1，D5 v1.0

## 文件

| 文件 | 作用 |
|---|---|
| `QueryExecutor` | 执行入口：`engineType() → String`，`execute(QueryRequest) → QueryResult` |
| `SchemaIntrospector` | 结构自省：`engineType() → String`，`introspect() → List<TableSchema>` |
| `QueryRequest` | 用例、引擎、语言、正文、参数、超时、行数上限（`engine` / `language` 为字符串） |
| `QueryResult` | 列、行、耗时、是否截断、证据来源 |
| `EvidenceSource` | `LIVE` / `RECORDED` / `SYNTHETIC`，归一化与校验 |
| `QueryParameters` | 通用可选参数绑定：`:name` 解析（跳过引号/注释/`$$`/`::`）与缺失参数补 `null` |
| `QueryExecutionException` | 带 caseId 与 engine 的执行异常 |
| `TableSchema` / `ColumnSchema` | 结构快照 |

## 兼容性规则

- 字段**只增不改**；新增字段必须有默认值。
- 引擎类型（`engine_profile.type`）与查询语言（`engine_profile.language`）均为字符串，不再有 `EngineType` / `QueryLanguage` 枚举；`CaseRunner` 按 `QueryExecutor.engineType()` 自动发现。新增非 JDBC 类型只需增加一个实现类，见 [`docs/extending.md`](../../../../../../../../../docs/extending.md)。
- 破坏性变更必须写 RFC（`docs/contracts.md`），M1 批准，并通知所有 owner。

## 测试要求

- 每个实现至少覆盖：正常结果、空结果、NULL、超时、行数截断、非法查询。
- 测试使用 Testcontainers 或 fixture，不依赖开发者本机数据库。

## 相关

- [契约文档](../../../../../../../../../docs/contracts.md)
- [executor 总览](../README.md)
