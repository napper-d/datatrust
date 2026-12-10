# executor/postgres — PostgreSQL 适配

> Owner：**M2**

## 职责

- JDBC 连接池、只读连接、语句超时、最大行数。
- PostgreSQL 方言处理：类型映射、`numeric`/`float8` 精度、时区。
- 结构自省：表、字段、主键、外键、行数。
- 实现 **11 条查询**：B01、B02、B05–B09、B11、B12–B14。
- Testcontainers PostgreSQL 集成测试。

## 关键点

- `review` 与 `product` 的关联要先过滤 `v8_class='movie'`。
- `entity_genre` 主键含 `source`；`entity_product` 主键只有 `asin`。
- `entity.year` 空值率高（61.78%），断言阈值按 ETL 基线设置。
- 结果中的 NULL 必须原样保留，交给 `compare` 归一化。

## 第一周

- D1：Testcontainers + 连接配置。
- D2：introspection + B01/B02。
- D3–D4：B05–B09。
- D5：24 项断言清单 + 前 6 项实现。

## DoD

- 11 条查询与 golden 一致（允许 `1e-6` 浮点容差）。
- 只读与超时生效。
- 集成测试在 CI 可跑。
- `docs/engine-postgres.md` 记录方言差异与坑。

## 相关

- [契约](../../../../../../../../../docs/contracts.md)
- [查询分配](../../../../../../../../../docs/roles.md#6-查询实现分配)
