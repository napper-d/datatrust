# 一致性判定与差异定位

各引擎以同一版本的 golden 为验收标准，分别判定查询结果。跨引擎对照用于定位差异。例如两个引擎都漏掉同一年份时，横向对照会显示一致，逐一对照 golden 则能定位缺失行。

验收库 `movie_dw_sample` 与 `20261202-sample` golden 来自同一份抽样数据。PostgreSQL 通过[通用 JDBC 执行器](../backend/src/main/java/com/example/datatrust/executor/jdbc/JdbcQueryExecutor.java)读取样本。[24 项规则](../packs/movie-dw/rules.yaml)用于抽样库冒烟测试，断言证据以 `scope=sample` 标明范围。

## 接入流程

1. `CaseRunner` 调用 `ResultAlignment.align`，按 golden 列名重排列，忽略列名的大小写和首尾空白。缺列、多列或返回列重名会报错。直接调用比较器时，调用方须先对齐两侧列，因为 `ComparisonInput` 共用一份列名。当前运行路径对 `mapByColumnName` 的两种取值都按名对齐。
2. 有 [套件](../packs/movie-dw/suite.yaml) 行键时，通过 `KeyedComparisonEngine.compare(input, keyColumns)` 传入。复合键按分量精确匹配，数值去除末尾多余的零，文本去首尾空白并保留大小写。键不使用浮点容差，避免不同 ID 被合并。
3. [比较器](../backend/src/main/java/com/example/datatrust/compare/ComparisonEngineImpl.java) 返回 `pass`、实际结果摘要 `resultHash`、差异 `diff` 和比较耗时 `elapsedMs`。以 `pass` 判定，容差内相等的值可能有不同摘要。

## 相等规则与匹配

逐格复用 `ValueEquality.equal`。NULL 只等于 NULL，现有两个 NullPolicy 取值行为相同。普通文本忽略首尾空白和大小写，带时区的时间按同一瞬间比较。NaN 与 NaN 相等，无穷大需同号，正负零相等。有限数值满足以下条件即相等，默认容差为 1e-6。

```text
|a - b| <= tolerance × max(1, |a|, |b|)
```

默认忽略行序并保留重复次数。普通集合会丢失重复行，直接按位置比较会误报乱序结果。需要检验顺序时设置 `ignoreRowOrder=false`。

无序模式先按键和 SHA-256 行摘要排序，用哈希桶查找精确候选，复核后每行只配对一次。剩余行在同键组内通过增广路重新分配。例如容差为 0.1、无键时，期望值为 0 和 0.09，实际值为 0 和 -0.09。若固定第一对 0，剩下两值相差 0.18。调整为 0 对 -0.09、0.09 对 0 后两对都合格。

排序耗时 O(n log n)，哈希建表平均 O(n)。至少 32 行且容差小于 1 的候选组尝试按区分度选列，用文本分桶或数值二分缩小范围。混合类型可能触发组内扫描。列区分度低或候选大量重叠时，逐格复核和重新配对的开销随候选集扩大。详见[2026-12-17 抽样基准数据](evidence/m2-stage6/README.md)。

## 读懂差异

以 B01 为例，若同一年期望 71 部、实际 70 部，内部 `Diff` 的 `missing` 和 `extra` 各记录一行，`mismatched` 再指出 `entity_count` 从 71 变成 70。三者描述同一处变化，统计时计为一次字段差异。重复行按 `count` 计数。无序比较中 `rowIndex` 是排序后的期望行下标。无键多行在无序模式下只报告行差集。

`GET /api/runs/{id}/diff` 返回存在差异的用例。[CaseDiffComposer](../backend/src/main/java/com/example/datatrust/suite/CaseDiffComposer.java) 在 `diff.summary` 中统计匹配、缺失、多出、字段差异和总行数，`diff.rows` 展示前 10 行差异。若引擎执行出错或跳过，可查看 `diff.unavailable` 中记录的原因。

该视图按键只保留首行，无键多行按位置展示。新增用例应优先选唯一键。排查重复键或无键乱序时，应核对比较器的行差集和原始结果。
