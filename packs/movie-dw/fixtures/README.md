# fixtures — 回放数据

> Owner：M3 ｜ 用途：`FixtureQueryExecutor` 回放、比较引擎单测、CI 无数据库运行

## 目录

```text
fixtures/
└─ queryresult/
   ├─ B01-postgres.json
   ├─ B01-hive.json
   └─ B01-neo4j.json
```

## QueryResult 回放格式

```json
{
  "caseId": "B01",
  "engine": "postgres",
  "columns": ["year", "movie_count"],
  "rows": [[1990, 120], [1991, 98]],
  "elapsedMs": 12,
  "truncated": false
}
```

- 文件名：`{caseId}-{engine}.json`。
- `rows` 允许乱序，用于验证比较层的行序无关。
- 这些是**样例数据**，不是真实 bench 结果；真实回放由 M3 从目标库录制。

## 用法

- `FakeQueryExecutor`：测试里按 caseId 返回预置 `QueryResult`。
- `FixtureQueryExecutor`（M3 实现）：从本目录读 JSON 并返回 `QueryResult`。
