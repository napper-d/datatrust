# pages · 页面清单

> 6 个页面全部调用真实 REST API，数据映射在 `src/data/adapters.js`，加载逻辑在 `src/data/usePlatform.js`。
> 代码 owner 统一为 **M1**；reviewer 只审数据形状与业务口径。

| 页面 | 路由（hash） | 代码 owner | 领域 reviewer | 依赖 API |
|---|---|---|---|---|
| 概览 | `#overview` | M1 | M1 | `/api/runs`、`/api/issues`、`/api/gates/{runId}` |
| 运行 | `#runs` | M1 | M3 | `/api/runs`、`/api/runs/{id}/results` |
| 差异 | `#diff` | M1 | M2 | `/api/runs/{id}/diff` |
| 证据 | `#evidence` | M1 | M1 | `/api/runs/{id}/results`、`/assertions`、`/api/gates/{runId}` |
| 发现 | `#findings` | M1 | M1 | `/api/issues`、`POST /api/issues`、`/api/issues/{id}/events`、`PATCH /api/issues/{id}` |
| 覆盖 | `#lineage` | M1 | M4 | `/api/suites/{id}/cases`、`/runs`、`/results`、`/issues`、`/gates/{runId}` |

## 约定

- 先做表格，再做可视化；不阻塞主流程。
- 所有页面必须能处理空数据、加载中、错误三种状态。
- 不在前端做比较或归一化，结果以后端为准。
- 后端尚未提供的字段一律降级为 `—` 或空态，不在前端伪造数据。
- 文案口径：被测对象是 ETL 的查询实现，产出是验收证据；表只作为血缘背景，不做 7×24 数据质量监控。
- 改字段先改 `adapters.js`，并同步 `docs/contracts.md` §9.6。
