# executor — 查询执行层

> Owner：**M1**（SPI）；**M2** PostgreSQL；**M3** Hive/Fixture；**M4** Neo4j。

## 子包

| 子包 | Owner | 内容 |
|---|---|---|
| [`spi`](spi/README.md) | M1 | `QueryExecutor`、`SchemaIntrospector`、请求/结果 DTO |
| [`postgres`](postgres/README.md) | M2 | JDBC + PostgreSQL 方言 |
| [`hive`](hive/README.md) | M3 | JDBC + Hive 方言 |
| [`neo4j`](neo4j/README.md) | M4 | Cypher + 图结果归一化 |
| [`fixture`](fixture/README.md) | M3 | 回放已记录结果 |

## 所有执行器共同约束

1. **只读**：连接设置 read-only；拒绝多语句与非查询语句。
2. **超时**：使用 `QueryRequest.timeoutMs`，到点取消。
3. **行数上限**：使用 `QueryRequest.maxRows`，超限置 `truncated=true`。
4. **参数绑定**：禁止字符串拼接；参数值允许 null。
5. **异常**：统一抛 `QueryExecutionException`，带 caseId 与 engine。
6. **不比较**：执行器只返回原始结果，归一化与比较属于 `compare`。

## 注册方式

每个实现声明为 Spring Bean，平台按 `engineType()` 路由：

```java
@Component
class PostgresQueryExecutor implements QueryExecutor {
    public EngineType engineType() { return EngineType.POSTGRES; }
    public QueryResult execute(QueryRequest request) { ... }
}
```

## 第一周

- M1：D2 发布 SPI v0.1，D5 冻结 v1.0。
- M2：PG 执行器 + B01/B02。
- M3：Hive spike 或 fixture + B01/B02。
- M4：Neo4j 执行器 + B01/B02/B09/S01。

## 相关

- [契约](../../../../../../../../docs/contracts.md)
- [测试策略](../../../../../../../../docs/testing.md)
