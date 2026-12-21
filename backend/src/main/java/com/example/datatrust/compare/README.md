# compare — 一致性比较引擎

[比较规则与联调说明](../../../../../../../../docs/compare.md)涵盖列对齐、重复行、浮点容差及差异页字段。

- [ComparisonEngineImpl](ComparisonEngineImpl.java) 实现无状态的一对一行匹配。
- [ValueEquality](ValueEquality.java) 供比较引擎和差异页共用。变更相等规则时同步核对 [Normalizer](Normalizer.java)、[RowHasher](RowHasher.java) 和候选索引，避免漏掉可匹配行。
- 在 backend 目录运行 `mvn "-Dtest=Comparison*Test,ValueEqualityTest,ResultAlignmentTest,CaseDiffComposerTest" test`。性能基准[单独运行](../../../../../../../../docs/evidence/m2-stage6/README.md)。
