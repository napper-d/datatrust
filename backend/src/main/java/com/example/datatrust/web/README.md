# web — REST API

> Owner：**M1**

## 职责

- 控制器、请求/响应 DTO、参数校验。
- 统一错误处理：`ApiError`（code、message、details、traceId）。
- OpenAPI 注解与示例。
- 分页封装 `PageResponse`。
- 不写业务逻辑：调用 `catalog` / `suite` / `compare` / `report` 等服务。

## 端点分组

| 前缀 | 内容 |
|---|---|
| `/api/engines` | 引擎注册与连接测试 |
| `/api/datasets` | 数据集导入与结构 |
| `/api/suites` | 套件导入与列表 |
| `/api/runs` | 触发运行、状态、结果、差异 |
| `/api/reports` | 报告导出 |
| `/api/issues` | 问题列表与状态流转 |
| `/api/lineage` | 影响分析 |
| `/api/gates` | Gate 评估 |
| `/api/observations` | 性能数据导入 |
| `/api/compare` | 质量/性能对比 |

完整草案见 [`docs/contracts.md`](../../../../../../../../docs/contracts.md)。

## 约定

- 使用 `application/json`；时间为 ISO-8601 UTC。
- 创建返回 `201` + `Location`；异步运行返回 `202` + `runId`。
- 错误使用 RFC 7807 风格字段。
- 不在 API 返回数据库密码或完整连接串。

## 第一周

- D2：`/api` 信息端点 + 引擎/数据集骨架。
- D3–D5：运行与结果端点，配合 B01 端到端。

## DoD

- Swagger UI 可完成“建引擎 → 导入套件 → 触发运行 → 看结果”。
- 错误响应有测试。
- DTO 与领域模型分离。

## 相关

- [契约](../../../../../../../../docs/contracts.md)
- [架构](../../../../../../../../docs/architecture.md)
