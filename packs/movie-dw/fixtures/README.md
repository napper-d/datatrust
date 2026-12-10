# fixtures — 回放数据

> Owner：M3 ｜ 用途：`FixtureQueryExecutor` 回放、CI 无数据库运行
> 状态：**目录当前为空**。第一份文件由 M3 在真实引擎上执行后录制产生。

## 目录约定

```text
fixtures/
├─ recorded/          # 真实引擎执行后录制的结果，可用于验收
│  └─ {caseId}-{engine}.json
└─ dev/               # 开发用样例，禁止进入验收运行
   └─ {caseId}-{engine}.dev.json
```

- `recorded/` 里的文件必须来自真实执行，带 `recordedAt`、`engineVersion`、`queryHash`、`recordedBy`。
- `dev/` 里的文件可以是手写的、极小的样例，只用于开发 `FixtureQueryExecutor` 和单元测试。
- 两个目录物理分开，验收运行只读 `recorded/`。

## QueryResult 回放格式

```json
{
  "caseId": "B01",
  "engine": "hive",
  "columns": ["year", "entity_count"],
  "rows": [[1900, 1], [1903, 1]],
  "elapsedMs": 12,
  "truncated": false,
  "source": "recorded",
  "recordedAt": "2026-12-15T10:00:00Z",
  "engineVersion": "Spark 3.5.1",
  "queryHash": "sha256:...",
  "recordedBy": "M3"
}
```

- 文件名：`{caseId}-{engine}.json`。
- `rows` 是数组，顺序与 `columns` 一致；行序由比较层做多重集，不要求与 golden 同序。
- `source` 只能是 `recorded`（`recorded/` 下）或 `dev`（`dev/` 下）。

## 三种证据来源，不能混用

| `source` | `test_result.evidence_source` | 含义 | 能用在哪 |
|---|---|---|---|
| `recorded` | `RECORDED` | 从真实引擎执行后录制 | 验收证据、演示、报告 |
| （不产生 fixture） | `LIVE` | 运行期直接连引擎执行 | 验收证据、演示、报告 |
| `dev` | `SYNTHETIC` | 手写或从 golden 复制的开发样例 | 只能用于开发与单测 |

- **`SYNTHETIC` 不能当作任何引擎的验收证据**：那等于拿标准答案和标准答案比较，比较结果没有验证意义。
- 验收运行时，`test_result` 必须记录 `evidence_source`；Gate 和报告要区分“现场 / 录制回放 / 合成”。
- 仓库里不保留从 golden 复制出来的整份结果文件；开发需要样例时只放极小的 `dev/` 文件。

## 用法

- `FakeQueryExecutor`：测试里按 caseId 返回代码里构造的 `QueryResult`，不读文件。
- `FixtureQueryExecutor`（M3 实现）：从 `recorded/`（或 `dev/`）读 JSON 并返回 `QueryResult`。

## 与 golden 的关系

- fixture 是“被测引擎返回了什么”，golden 是“标准答案应该是什么”。
- 两边必须独立产生：fixture 来自被测引擎，golden 来自 ETL bench 的参考实现。
- 数值必须来自实际查询，不能手写，也不能从 golden 复制。
