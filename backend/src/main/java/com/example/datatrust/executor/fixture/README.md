# executor/fixture — 结果回放

> Owner：**M3**

> 状态（2026-12-23）：已实现 `FixtureQueryExecutor` + `FixtureMissingException`：
> 只读 `packs/movie-dw/fixtures/recorded/{caseId}-hive.json`，校验 `source=recorded`、录制元数据与
> `queryHash=sha256(CRLF→LF 的 SQL)`，回放证据来源为 `RECORDED`。缺文件由 `CaseRunner` 记 `SKIPPED`；
> 损坏/来源不符/queryHash 过期记 `ERROR`。仓库含 10 个真实 Spark 3.5.10 录制的 hive fixture
> （10/10 golden match；`RecordedHiveFixturesTest` 回放通过）。live 路径 2026-12-22 已在 Docker
> `datatrust-spark` + sample 上 10 条全部 `LIVE`/`PASS`（证据见 `docs/engine-hive.md` §4/§9）。

## 职责

- 读取已记录的查询结果（来自 bench 或上一次运行），按 `caseId × engine` 回放。
- 让 CI、离线演示、Hive 不可用时仍能跑完整套件。
- 明确标记 `engine=FIXTURE`，报告中不得伪装成真实执行。

## 文件格式

```text
packs/movie-dw/fixtures/
├─ recorded/            # 真实引擎执行后录制，可用于验收
│  └─ {caseId}-{engine}.json
└─ dev/                 # 手写/极小样例，禁止进入验收运行
   └─ {caseId}-{engine}.dev.json
```

```json
{
  "caseId": "B01",
  "engine": "hive",
  "recordedAt": "2026-12-15T10:00:00Z",
  "engineVersion": "Spark 3.5.10",
  "queryHash": "sha256:...",
  "recordedBy": "M3",
  "columns": ["year", "entity_count"],
  "rows": [[1994, 120], [1995, 98]],
  "elapsedMs": 4210,
  "source": "recorded"
}
```

## 规则

- 回放结果不参与性能结论，只参与正确性比较。
- `recorded/` 写入 `evidence_source=RECORDED`；`dev/` 写入 `SYNTHETIC`，验收运行直接拒绝。
- 文件缺失时返回 `SKIPPED`，不是 `ERROR`。
- 不保留从 golden 复制的整份结果文件。

## 第一周

- D1：定义文件格式与加载器。
- D2：B01/B02 真实录制 + 回放。
- D3–D5：接入 suite 执行链。

## DoD

- 断网可跑 B01/B02。
- 缺 fixture 时行为可预测。
- 与 live 结果的差异可对比。

## 相关

- [Hive 适配](../hive/README.md)
- [测试策略](../../../../../../../../../docs/testing.md)
