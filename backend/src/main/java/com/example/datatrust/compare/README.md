# compare — 归一化、比较与差异

> Owner：**M2**（一致性比较引擎）

## 职责

- 列映射与类型归一化：数值、字符串、时间、布尔。
- NULL / NaN / Infinity / `-0.0` 统一处理。
- 浮点容差（默认 `1e-6`），小数位按契约配置。
- 行序无关比较：canonical row hash + count map，O(n)。
- 差异输出：缺失行、多余行、字段级不一致、行数不一致。
- 与 golden 比较，产出 `PASS` / `FAIL` 与可读 diff。

## 已交付的地基（M1，可以直接用）

- [`ValueEquality`](ValueEquality.java)：取值相等与行 key 的唯一规则（`null`、数值容差、`trim + lowercase`）。
  比较引擎和差异视图都调用它，**不要另写一套**，否则会出现「Gate 说 PASS、差异页说 MISMATCH」。
- `ComparisonEngine` / `ComparisonInput` / `ComparisonOutcome` / `Diff` 四个类型已冻结，见契约 §9.1。
  目前没有 Spring Bean，`CaseRunner` 找不到实现时把结果记成 `ERROR`（不伪造 PASS）。

## 算法要点

```text
for each row:
    key = canonicalRowHash(row)
    counts[key] += 1
compare counts(expected) vs counts(actual)
    missing = expected - actual
    extra   = actual - expected
```

- 不逐行两两扫描（bench 的 `compare.py` 是 O(n×m)，这里是实质改进）。
- 哈希必须包含列顺序与归一化后的值。
- 差异保留原始值，便于定位。

## 不做

- 模糊匹配、语义等价、LLM 判断。
- 跨引擎的“自动修数据”。

## 第一周

排期以 [`docs/tasks/m2.md`](../../../../../../../../docs/tasks/m2.md) 为准：

- D1：`Normalizer` + `RowHasher` + 单测。
- D2：`ComparisonEngineImpl` + `Diff` + 单测。
- D3–D4：PG 执行器 + 11 条查询。
- D5：跨引擎比较联调 + `docs/compare.md`。

## DoD

- 单元测试覆盖 NULL、浮点、`-0.0`、行序、重复行、空结果。
- 1 万行比较在 1 秒内完成（本地基准）。
- 差异可直接渲染到 UI。

## 相关

- [契约](../../../../../../../../docs/contracts.md)
- [测试策略](../../../../../../../../docs/testing.md)
