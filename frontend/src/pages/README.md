# pages — 页面清单

> 当前是 mock 原型：6 个页面全部使用 `src/data/mock.js`，只连接 `/actuator/health` 与 `/api` 做连通性展示。
> 代码 owner 统一为 **M1**；reviewer 只审数据形状与业务口径。

| 页面 | 路由（hash） | 代码 owner | 领域 reviewer | 依赖 API（计划） |
|---|---|---|---|---|
| 概览 | `#overview` | M1 | — | `/api/runs?limit=8`、`/api/gates/latest` |
| 运行 | `#runs` | M1 | M3 | `/api/runs`、`/api/runs/{id}`、`/results` |
| 差异 | `#diff` | M1 | M2 | `/api/runs/{id}/diff` |
| 证据 | `#evidence` | M1 | M1 | `/api/runs/{id}/results`、`/api/gates/{runId}` |
| 发现 | `#findings` | M1 | M1 | `/api/issues`、`PATCH /api/issues/{id}` |
| 覆盖 | `#lineage` | M1 | M4 | `/api/lineage/coverage`、`/api/lineage/{nodeId}/impact` |

## 约定

- 先做表格，再做可视化；不阻塞主流程。
- 所有页面必须能处理空数据、加载中、错误三种状态。
- 不在前端做比较或归一化，结果以后端为准。
- 文案口径：被测对象是 ETL 的查询实现，产出是验收证据；表只作为血缘背景，不做 7×24 数据质量监控。
- 逐页替换 `mock.js`，不要一次性删除；改字段必须同步 mock 并通知全员。
