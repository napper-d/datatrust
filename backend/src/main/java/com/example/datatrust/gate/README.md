# gate — 质量门禁

> Owner：**M1**

## 职责

- 根据一次运行的结果评估 `PASS` / `WARN` / `BLOCK`。
- 策略运行时从 `packs/<packId>/gate.yaml` 读取（`GatePolicyLoader`），不硬编码；缺失时回落内置默认策略。
- 输出原因列表与实际使用的策略快照，供报告与 UI 展示。
- 提供 `POST /api/gates/evaluate`。
- 可被 CI 调用：`BLOCK` 对应非零退出码（`exitCodes` 随策略快照保存）。

## 策略加载

- `GateService` 按本次运行所属套件快照的 `source`（形如 `packs/movie-dw`）定位 pack，读取其中的 `gate.yaml`；
  每次评估（运行收尾或 `POST /api/gates/evaluate`）都会重新读取。
- 实际使用的策略连同 `source` 写入 `gate_result.policy`，`GET /api/gates/{runId}` 返回同一份快照。
- 文件缺失或定位不到 pack：回落 `GatePolicy.defaults()`（`source: "built-in defaults"`，取值与 `packs/movie-dw/gate.yaml` 一致）。
- 文件存在但含未知字段、类型错误或取值非法：加载失败并报错，不静默忽略。

## 默认策略（`packs/movie-dw/gate.yaml` 与内置默认值一致）

| 条件 | 决策 |
|---|---|
| 任一契约用例 `FAIL` / `ERROR`（未被豁免） | `BLOCK` |
| 任一 `CRITICAL` 断言失败 | `BLOCK` |
| 有实现没有执行结果（`SKIPPED` 不算） | `BLOCK` |
| `SYNTHETIC` 证据 | `BLOCK`（任何开关都不能放开） |
| 全部用例通过，但存在已接受豁免 | `WARN` |
| 仅 `RECORDED` 覆盖的引擎 | `WARN`（报告标注） |
| 其余 | `PASS` |

> 查询验收按 **100% 用例通过** 判定；`WARN` 只记录已接受（`ACCEPTED`）的告警或显式豁免，不能掩盖失败。

## 策略开关

| 开关 | `true`（默认） | `false` |
|---|---|---|
| `requireAllPass` | 缺失实现 → `BLOCK` | 缺失实现不阻断（套件无用例仍 `BLOCK`） |
| `blockOnCaseFailure` | 未豁免失败/错误 → `BLOCK` | 降级为 `WARN` |
| `blockOnCriticalAssertion` | `CRITICAL` 断言失败 → `BLOCK` | 降级为 `WARN` |
| `warnOnAcceptedOnly` | 已接受豁免 → `WARN` | 视为通过，不产生理由 |
| `warnOnFixtureOnly` | `RECORDED` 证据 → `WARN` | 不产生告警 |
| `ignoreSeverity` | 列出的严重级别失败时忽略（默认 `[LOW]`） | — |
| `blockOnCoreQueryFailure` / `warnPerformanceRegression` | 保留字段：解析并写入快照，暂不参与判定 | — |

## 退出码

| 决策 | 默认退出码 |
|---|---|
| `PASS` | 0 |
| `WARN` | 0（CI 可配置为失败） |
| `BLOCK` | 1 |

## 相关

- [契约 §6](../../../../../../../../docs/contracts.md)
- [报告](../report/README.md)
- [测试策略](../../../../../../../../docs/testing.md)
