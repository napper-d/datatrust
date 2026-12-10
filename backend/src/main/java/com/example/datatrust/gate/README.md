# gate — 质量门禁

> Owner：**M1**

## 职责

- 根据一次运行的结果评估 `PASS` / `WARN` / `BLOCK`。
- 策略来自 `packs/*/gate.yaml` 或请求体，不硬编码。
- 输出原因列表，供报告与 UI 展示。
- 提供 `POST /api/gates/evaluate`。
- 可被 CI 调用：`BLOCK` 对应非零退出码。

## 默认策略（可在 pack 中覆盖）

| 条件 | 决策 |
|---|---|
| 任一契约用例 `FAIL`（未被豁免） | `BLOCK` |
| 任一 `CRITICAL` 断言失败 | `BLOCK` |
| 全部用例通过，但存在已接受告警/豁免 | `WARN` |
| 仅 `RECORDED` 覆盖的引擎 | `WARN`（报告标注） |
| 性能回归 > 20% | `WARN` |
| 其余 | `PASS` |

> 查询验收按 **100% 用例通过** 判定；`WARN` 只记录已接受（`ACCEPTED`）的告警或显式豁免，不能掩盖失败。

## 退出码

| 决策 | 退出码 |
|---|---|
| `PASS` | 0 |
| `WARN` | 0（CI 可配置为失败） |
| `BLOCK` | 1 |

## 第一周

- D5：策略模型 + 评估骨架。

## DoD

- 策略可配置、可测试。
- 评估结果写入 `gate_result`。
- 报告与 UI 使用同一结论。

## 相关

- [报告](../report/README.md)
- [测试策略](../../../../../../../../docs/testing.md)
