# Neo4j 引擎说明

> Owner：M4 ｜ 更新：2026-12-09 ｜ 状态：待第一周填写

## 连接

- URI：`bolt://localhost:7687`
- 用户：`neo4j` / 环境变量 `NEO4J_PASSWORD`
- 驱动：`org.neo4j.driver:neo4j-java-driver`
- 只读会话：`session.executeRead(...)`

## 查询范围（12 条）

B01、B02、B05、B06、B07、B08、B09、B10、B11、S01、S02、S03。

## 方言与坑

| 主题 | 说明 |
|---|---|
| 只读 | 只用 `MATCH` / `WITH` / `RETURN`；禁止 `CREATE` / `MERGE` / `SET` / `DELETE` |
| NULL | Cypher 的 `null` 与 SQL NULL 语义接近但不完全相同 |
| 排序 | `ORDER BY` 对混合类型不稳定；输出前统一类型 |
| 列表 | `collect()` 顺序不保证，必须显式排序 |
| 映射 | 返回 Map 时键顺序不保证，归一化要按列名 |
| 数值 | 整数与浮点区分；比例计算用 `toFloat()` |
| 路径 | 路径对象需转成稳定结构再比较 |
| 数组输出 | S01 的 `genres`/`directors`/`cast` 输出紧凑 JSON，顺序必须与 golden 一致 |

## 只读与保护

- `QueryRequest.timeoutMs` 映射到事务超时。
- 最大行数由平台截断；必要时在 Cypher 中 `LIMIT`。
- 连接失败与认证失败要区分错误码。

## 验证

```bash
# 集成测试（需要 Docker）
mvn -f backend/pom.xml test -Dtest=Neo4jExecutorTest
```

## 待办

- [ ] 第一周补全 12 条 Cypher。
- [ ] 图结果归一化的单元测试。
- [ ] 记录索引/约束使用情况（只读，不改上游库）。
- [ ] 与 golden 做 B01/B02/B09 对比。
- [ ] 血缘查询复用本文的只读会话。

## 相关

- [查询目录](../packs/movie-dw/queries/neo4j/README.md)
- [血缘模块](../backend/src/main/java/com/example/datatrust/lineage/README.md)
- [契约](contracts.md)
