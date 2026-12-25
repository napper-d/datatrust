# compare — 一致性比较引擎

[比较规则与联调说明](../../../../../../../../docs/compare.md)涵盖列对齐、重复行、浮点容差及差异页字段。

各引擎独立对照 golden 验收，跨引擎对照用于诊断。排查时先核对 `ResultAlignment` 对齐后的列名和行键，再查看比较器返回的 `pass` 和 `diff`。

- [ComparisonEngineImpl](ComparisonEngineImpl.java) 实现无状态的一对一行匹配。混合类型可能触发组内扫描，低区分度列和重叠候选会增加逐格复核次数。
- [ValueEquality](ValueEquality.java) 供比较引擎和差异页共用。变更相等规则时同步核对 [Normalizer](Normalizer.java)、[RowHasher](RowHasher.java) 和候选索引，避免漏掉可匹配行。
- 在 backend 目录运行 `mvn "-Dtest=Comparison*Test,ValueEqualityTest,ResultAlignmentTest,CaseDiffComposerTest" test`。历史基准与[复现方法](../../../../../../../../docs/evidence/m2-stage6/README.md)。
