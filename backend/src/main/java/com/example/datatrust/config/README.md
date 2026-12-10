# config — 应用配置

> Owner：**M1**

## 职责

- `JmsConfig`：`@EnableJms`，队列常量在 `common.QueueNames`。
- `OpenApiConfig`：API 元数据。
- `ExecutorProperties`：执行超时与行数上限。
- Jackson：UTC、ISO-8601、`non_null`。
- 后续：`SecurityConfig`（仅本地访问，不做 RBAC）、`WebConfig`（CORS）。

## 配置来源

1. `application.yml` 默认值。
2. 环境变量覆盖（`DATATRUST_*`、`SERVER_PORT`）。
3. `docker/docker-compose.yml` 注入。

## 约定

- 密码只从环境变量读取，不写入仓库。
- 新增配置必须有默认值，保证 `mvn spring-boot:run` 可直接启动。
- 配置项变更写入 [`docs/runbook.md`](../../../../../../../../docs/runbook.md)。

## 相关

- [运行手册](../../../../../../../../docs/runbook.md)
- [ADR-0001](../../../../../../../../docs/decisions/ADR-0001-jms-over-jta.md)
