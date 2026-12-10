# golden — 标准答案

> Owner：M1 ｜ 格式：见 [`../../docs/contracts.md`](../../docs/contracts.md) §9.4

每个用例一个 JSON，命名 `{caseId}.json`。

```json
{
  "caseId": "B01",
  "goldenVersion": "v3",
  "recordedAt": "2026-12-08T10:00:00Z",
  "columns": ["year", "movie_count"],
  "rows": [[1990, 120], [1991, 98]]
}
```

## 来源

- 真实 golden 从 ETL 项目的 bench 结果导入，**不重新录制**。
- 当前仓库里的 `B01.json` 是**样例占位**（`"source": "sample"`），只用于让 M2 先开发比较引擎。
- 导入真实 golden 后，把 `source` 改为 `etl-bench`，并在 `goldenVersion` 里写清版本。

## 规则

- `rows` 允许乱序；比较层负责多重集。
- 列顺序必须与查询的 `SELECT` 一致。
- 浮点值保留原始精度，不在 golden 里预先四舍五入。
