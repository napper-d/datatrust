# suite — 套件、用例、运行与结果

> Owner：**M1**（模型与导入）/ **M3**（运行编排）

## 职责

- `TestSuite` / `QueryCase`：从 `packs/*/suite.yaml` 导入。
- `TestRun`：一次运行的聚合根，状态 `PENDING → RUNNING → SUCCESS/FAILED/CANCELLED`。
- `TestResult`：`QueryCase × EngineProfile` 的执行结果，append-only。
- 单条执行（M1 组装层）：`CasePlanner` 组装计划、`CaseRunner` 执行并比较、`ResultRecorder` 唯一写入口。
- 运行编排（M3）：创建 Run、事务提交后投递 JMS、消费、重试、死信。
- 幂等：`runId` 唯一，重复消息不重复执行；同一 `(run, case, engine)` 结果行 upsert。

## 状态机

```text
PENDING ──▶ RUNNING ──▶ SUCCESS
                  └───▶ FAILED
PENDING ──▶ CANCELLED
```

## 契约

- `suite.yaml` schema 见 [`docs/contracts.md`](../../../../../../../../docs/contracts.md)。
- 查询正文按引擎放在 `packs/movie-dw/queries/{engine}/`，suite 只引用文件。
- 结果写入 `test_result`，同一 `(run, case, engine)` 覆盖同一行，不产生重复证据。
- 编排层只调用 `CaseRunner.run(...)`，不直接执行查询、不直接写结果表。

## 第一周

- M1（D1–D2）：实体、Repository、`POST /api/runs` 骨架、suite 导入器、`GET /api/runs/{id}`。
- M1（D3）：`CasePlanner` / `CaseRunner` / `ResultRecorder` / `ResultAlignment`。
- M3（D1–D5）：状态机、`ExecutorRegistry`、JMS 投递/消费、幂等、重试/DLQ、取消。
- 联调：用 `FakeQueryExecutor` 跑通 B01 端到端。

## DoD

- 一条 `suite.yaml` 能导入为 Suite + Cases。
- 创建 Run 后能看到 `PENDING → RUNNING → SUCCESS`。
- 失败可重试，超过次数进 DLQ。
- 集成测试覆盖状态流转。

## 相关

- [契约](../../../../../../../../docs/contracts.md)
- [测试策略](../../../../../../../../docs/testing.md)
