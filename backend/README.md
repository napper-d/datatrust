# backend — Spring Boot 应用

> Owner：M1（平台核心）；各引擎子包由 M2/M3/M4 负责，见 [`src/main/java/com/example/datatrust/`](src/main/java/com/example/datatrust/)。

## 技术栈

- Java 21、Spring Boot 3.5
- Spring Web / Validation / Data JPA / Actuator
- Spring JMS + ActiveMQ Classic（本地内嵌，Docker 外部）
- Flyway + PostgreSQL（元数据）
- Springdoc OpenAPI
- JUnit 5、Testcontainers

## 运行

```bash
# 需要先启动 PostgreSQL（见 ../docker/README.md）
mvn -f pom.xml spring-boot:run
```

或从仓库根目录：

```bash
mvn -f backend/pom.xml spring-boot:run
```

| 地址 | 说明 |
|---|---|
| `GET /api` | 系统信息 |
| `GET /actuator/health` | 健康检查 |
| `GET /swagger-ui.html` | API 文档 |
| `GET /api-docs` | OpenAPI JSON |

## 测试

```bash
mvn test
```

- 单元测试不需要 Docker。
- `DataTrustApplicationTests` 使用 Testcontainers PostgreSQL；无 Docker 时自动跳过。

## 包所有权

| 包 | Owner | README |
|---|---|---|
| `catalog` | M1（模型）/ M2·M3·M4（introspector） | [catalog](src/main/java/com/example/datatrust/catalog/README.md) |
| `suite` | M1（模型/导入）/ M3（编排） | [suite](src/main/java/com/example/datatrust/suite/README.md) |
| `executor` | M1（SPI）/ 各引擎 owner | [executor](src/main/java/com/example/datatrust/executor/README.md) |
| `compare` | M2 | [compare](src/main/java/com/example/datatrust/compare/README.md) |
| `assertion` | M1（执行器）/ M2（规则） | [assertion](src/main/java/com/example/datatrust/assertion/README.md) |
| `issue` | M1 | [issue](src/main/java/com/example/datatrust/issue/README.md) |
| `report` | M1（SPI）/ M2（质量渲染） | [report](src/main/java/com/example/datatrust/report/README.md) |
| `gate` | M1 | [gate](src/main/java/com/example/datatrust/gate/README.md) |
| `lineage` | M4 | [lineage](src/main/java/com/example/datatrust/lineage/README.md) |
| `observation` | M3 | [observation](src/main/java/com/example/datatrust/observation/README.md) |
| `web` | M1 | [web](src/main/java/com/example/datatrust/web/README.md) |
| `config` | M1 | [config](src/main/java/com/example/datatrust/config/README.md) |
| `common` | M1 | [common](src/main/java/com/example/datatrust/common/README.md) |

## 约定

1. **只读执行**：目标库连接必须设置 read-only；元数据库可写。
2. **事务边界**：创建 `TestRun` 与投递消息分离，消息在事务提交后发送。
3. **异常**：执行层抛 `QueryExecutionException`，由 `web` 统一映射为 `ApiError`。
4. **契约**：SPI 修改必须走 `docs/contracts.md` 的 RFC 流程。
5. **配置**：新增配置项写入 `application.yml`，并提供环境变量覆盖。

## 相关文档

- [架构](../docs/architecture.md)
- [契约](../docs/contracts.md)
- [测试策略](../docs/testing.md)
- [运行手册](../docs/runbook.md)
