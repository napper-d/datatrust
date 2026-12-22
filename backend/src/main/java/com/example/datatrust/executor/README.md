# executor — 查询执行层

> Owner：**M1**（SPI + 通用 JDBC）；**M3** Hive/Fixture；**M4** Neo4j。PostgreSQL 由 M2 维护查询与规则、评审 JDBC 连接/只读语义。

## 子包

| 子包 | Owner | 内容 |
|---|---|---|
| [`spi`](spi/README.md) | M1 | `QueryExecutor`、`SchemaIntrospector`、请求/结果 DTO、`QueryParameters` |
| [`jdbc`](jdbc/README.md) | M1 | 通用 JDBC 执行器与连接池（`type: JDBC`，任意 JDBC 数据库零 Java 代码接入） |
| [`hive`](hive/README.md) | M3 | JDBC + Hive 方言 |
| [`neo4j`](neo4j/README.md) | M4 | Cypher + 图结果归一化 |
| [`fixture`](fixture/README.md) | M3 | 回放已记录结果 |

## 所有执行器共同约束

1. **只读**：连接设置 read-only；拒绝多语句与非查询语句。
2. **超时**：使用 `QueryRequest.timeoutMs`，到点取消。
3. **行数上限**：使用 `QueryRequest.maxRows`，超限置 `truncated=true`。
4. **参数绑定**：禁止字符串拼接；参数值允许 null；缺失的可选参数由执行器补 null。
5. **异常**：统一抛 `QueryExecutionException`，带 caseId 与 engine。
6. **不比较**：执行器只返回原始结果，归一化与比较属于 `compare`。

## 注册方式

每个实现声明为 Spring Bean，平台按 `engineType()` 字符串路由（与 `engine_profile.type` 对应）：

```java
@Component
class FooQueryExecutor implements QueryExecutor {
    public String engineType() { return "FOO"; }
    public QueryResult execute(QueryRequest request) { ... }
}
```

- `JDBC` 已由通用 `JdbcQueryExecutor` 提供，新 JDBC 数据库只需在 `packs/<id>/engines/<name>.yaml` 写 `type: JDBC`，**不写 Java**。
- 非 JDBC 引擎写一个实现类即可，步骤见 [`docs/extending.md`](../../../../../../../../docs/extending.md) §2。

## 相关

- [契约](../../../../../../../../docs/contracts.md)
- [扩展指南](../../../../../../../../docs/extending.md)
- [测试策略](../../../../../../../../docs/testing.md)
