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
  "columns": ["year", "entity_count"],
  "rows": [[1900, 1], [1903, 1]],
  "elapsedMs": 12,
  "truncated": false
}
```

- 文件名：`{caseId}-{engine}.json`。
- `rows` 故意乱序，用于验证比较层的行序无关（多重集）。
- 三个引擎的 `B01` 行集**完全相同**，只是顺序不同；比较结果应为 PASS。
- 当前只有 B01 样例；M3 按需为其余用例录制/生成 fixture。

## 用法

- `FakeQueryExecutor`：测试里按 caseId 返回预置 `QueryResult`。
- `FixtureQueryExecutor`（M3 实现）：从本目录读 JSON 并返回 `QueryResult`。

## 与 golden 的关系

- fixture 是“被测引擎返回了什么”，golden 是“标准答案应该是什么”。
- 生成方式：以 `golden/B01.json` 为基准，固定随机种子打乱行序；不修改数值。
- 真实回放由 M3 从目标库执行后录制，数值必须来自实际查询，不能手写。
