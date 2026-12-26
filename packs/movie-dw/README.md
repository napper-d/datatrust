# packs/movie-dw — 电影数据集包

> Owner：**M1**（`suite.yaml`、`gate.yaml`、golden 导入）；**M2**（`rules.yaml`、PG 查询）；**M3**（Hive 查询、`recorded/` 回放）；**M4**（Neo4j 查询）。
> 数据集：`movie_dw`，版本 `20261202`；golden 基于 `20261202-sample` 抽样库。

## 目录

```text
packs/movie-dw/
├─ suite.yaml              17 条契约 / 51 个引擎实现（PG / Hive / Neo4j 各 17）
├─ rules.yaml              数据质量规则（24 项断言的子集 + 导入说明）
├─ gate.yaml               Gate 策略（100% 口径）
├─ engines/
│  ├─ postgres.yaml        M2
│  ├─ hive.yaml            M3
│  └─ neo4j.yaml           M4
├─ queries/
│  ├─ postgres/            M2：B01–B14、S01–S03（17 条）
│  ├─ hive/                M3：B01–B14、S01–S03（17 条）
│  └─ neo4j/               M4：B01–B14、S01–S03（17 条）
├─ golden/                 19 个 golden（17 条契约 + B03/B14 变体）
└─ fixtures/                回放数据（当前为空，由 M3 录制后产生）
   ├─ recorded/             真实执行后录制，可用于验收
   └─ dev/                  开发样例，禁止进入验收运行
```

## 契约与实现

- **17 条契约**：B01–B14（业务）、S01–S03（展示）。
- **51 个实现**：同一契约在 PostgreSQL、Hive、Neo4j 三个引擎上的查询实现，每个用例三条；分配见 [`../../docs/roles.md`](../../docs/roles.md) §5。
- 9 条 ETL 扩展查询（`E*`）没有 golden，不纳入本套件。
- `suite.yaml` 只引用文件，不内联 SQL/Cypher；查询正文在 `queries/{engine}/`。
- 参数、输出列、排序与 golden 的对应关系以 `suite.yaml` 为准。

## 约定

1. 文件命名：`<CASE_ID>.sql` / `<CASE_ID>.cypher`，与 `suite.yaml` 一致。
2. 参数：SQL 用命名参数 `:param`；Cypher 用 `$param`。
3. 每个查询文件顶部注释写明：用例、owner、golden、已知限制。
4. 不在 pack 中放凭据；密码用环境变量。
5. golden 不手改；更新走 `scripts/import_golden.py` 重新导入。

## 数据来源

- 原始交付包：2.29 GiB SQLite，不在仓库内。
- 抽样库：`sample.sqlite`（约 104 MiB），由 ETL 项目 `scripts/make_sample.py` 生成。
- 获取方式与校验：[`../../docs/runbook.md`](../../docs/runbook.md) §2.1。
- 上游查询目录（只读参考）：ETL 项目 `bench/catalog/queries.yaml`。

## 相关

- [契约](../../docs/contracts.md)
- [查询分配](../../docs/roles.md#5-查询实现分配)
- [路线图](../../docs/roadmap.md)
