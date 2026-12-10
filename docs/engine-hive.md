# Hive / Spark 引擎说明

> Owner：M3 ｜ 更新：2026-12-09 ｜ 状态：待第一周填写

## 连接

- 目标库：`movie_dw`
- 连接串示例：`jdbc:hive2://localhost:10000/movie_dw`
- 演示模式：`fixture`（默认）/ `live`
- 决策背景：[ADR-0004](decisions/ADR-0004-hive-fixture.md)

## 查询范围（10 条）

B01、B02、B03、B04、B05、B06、B07、B08、B09、B11。

## 方言与坑

| 主题 | 说明 |
|---|---|
| 类型 | 隐式转换少，显式 `CAST`；`decimal` 精度要固定 |
| NULL 排序 | 与 PG 不同，必要时显式处理 |
| 日期 | `year()` / `month()` / `date_format` 与 PG 不一致 |
| 补 0 | B03/B04 需要构造完整周期序列再左连接 |
| 字符串 | `lower()`、`like` 行为需实测 |
| 聚合 | `collect_list` 顺序不稳定，输出前要排序 |
| 性能 | 启动与编译慢，不适合现场临时跑 |
| 事务 | 无事务，不能做写操作 |

## 演示策略

1. 默认 fixture：回放 `packs/movie-dw/fixtures/queryresult/` 下的 `*-hive.json`。
2. 若现场 live 可用，切换 `demoMode: live`，报告中标注。
3. 不承诺现场性能对比；性能数字标注来源与数据版本。

## 证据来源

| 情况 | `evidence_source` | 能否作为验收证据 |
|---|---|---|
| 现场连 Hive 执行 | `LIVE` | ✅ |
| 在真实 Hive 上跑过并录下 fixture | `RECORDED` | ✅ |
| 从 golden 复制的 fixture | `SYNTHETIC` | ❌ 只能用于开发 |

- 当前仓库里的 `B01-hive.json` 是 `SYNTHETIC`，**不是** Hive 的验收证据。
- 若第一周内无法获得真实 Hive/Spark 环境，Hive 的 10 条在验收运行中记 `SKIPPED`，并在报告里单列“未验证项”。

## 验证

```bash
# fixture 回放（不需要 Hive）
mvn -f backend/pom.xml test -Dtest=FixtureExecutorTest
```

## 待办

- [ ] **D3 前给出环境结论**：本机/实验室能否起 Hive 或 Spark；结论写进本文。
- [ ] 补全 10 条 SQL 与限制说明。
- [ ] Hive DDL 与 SQLite → Parquet 装载脚本（可重复执行）。
- [ ] 环境可用时录制 B01/B02 的 fixture，带 `recordedAt`、`engineVersion`、`queryHash`。
- [ ] 与 PG 的差异（NULL、日期、精度）逐条记录。

## 相关

- [查询目录](../packs/movie-dw/queries/hive/README.md)
- [fixture 执行器](../backend/src/main/java/com/example/datatrust/executor/fixture/README.md)
- [测试策略](testing.md)
