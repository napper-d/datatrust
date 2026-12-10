# executor/fixture — 结果回放

> Owner：**M3**

## 职责

- 读取已记录的查询结果（来自 bench 或上一次运行），按 `caseId × engine` 回放。
- 让 CI、离线演示、Hive 不可用时仍能跑完整套件。
- 明确标记 `engine=FIXTURE`，报告中不得伪装成真实执行。

## 文件格式

```text
packs/movie-dw/fixtures/
├─ hive/B01.json
├─ hive/B02.json
└─ ...
```

```json
{
  "caseId": "B01",
  "engine": "HIVE",
  "recordedAt": "2026-12-08T10:00:00Z",
  "columns": ["year", "entity_count"],
  "rows": [[1994, 120], [1995, 98]],
  "elapsedMs": 4210
}
```

## 规则

- 回放结果不参与性能结论，只参与正确性比较。
- 报告中标注 `fixture`，Gate 默认不把 fixture 当作 live 证据。
- 文件缺失时返回 `SKIPPED`，不是 `ERROR`。

## 第一周

- D1：定义文件格式与加载器。
- D2：B01/B02 fixture 回放。
- D3–D5：接入 suite 执行链。

## DoD

- 断网可跑 B01/B02。
- 缺 fixture 时行为可预测。
- 与 live 结果的差异可对比。

## 相关

- [Hive 适配](../hive/README.md)
- [测试策略](../../../../../../../../../docs/testing.md)
