# suite — 套件、用例、运行与结果

> Owner：**M1**

## 职责

- `TestSuite` / `QueryCase`：从 `packs/*/suite.yaml` 导入。
- `TestRun`：一次运行的聚合根，状态 `PENDING → RUNNING → SUCCESS/FAILED/CANCELLED`。
- `TestResult`：`QueryCase × EngineProfile` 的执行结果，append-only。
- 运行编排：创建 Run、事务提交后投递 JMS、消费、重试、死信。
- 幂等：`runId` 唯一，重复消息不重复执行。

## 状态机

```text
PENDING ──▶ RUNNING ──▶ SUCCESS
                  └───▶ FAILED
PENDING ──▶ CANCELLED
```

## 契约

- `suite.yaml` schema 见 [`docs/contracts.md`](../../../../../../../../docs/contracts.md)。
- 查询正文按引擎放在 `packs/movie-dw/queries/{engine}/`，suite 只引用文件。
- 结果写入 `test_result`，不覆盖历史。

## 第一周

- D1：实体、Repository、`POST /api/runs` 骨架。
- D2：suite 导入器 + `GET /api/runs/{id}`。
- D3–D4：mock executor 跑通 B01 端到端。
- D5：JMS 投递/消费最小闭环。

## DoD

- 一条 `suite.yaml` 能导入为 Suite + Cases。
- 创建 Run 后能看到 `PENDING → RUNNING → SUCCESS`。
- 失败可重试，超过次数进 DLQ。
- 集成测试覆盖状态流转。

## 相关

- [契约](../../../../../../../../docs/contracts.md)
- [测试策略](../../../../../../../../docs/testing.md)
