# Hive / Spark 引擎说明

> Owner：M3 ｜ 更新：2026-12-23 ｜ 状态：**执行器 / 10 条 SQL / recorded fixtures 已交付；Docker `datatrust-spark` + sample 装载已实测**
> fixture 回放证据来自真实 Spark 3.5.10 执行（见 §5）；HiveServer2 live 路径已用本机 PySpark 验证 B01，
> 2026-12-22 起 Docker compose 的 `datatrust-spark` 装载 sample 后，真实运行 #13 的 10 条 Hive 查询全部 `LIVE` / `PASS`。
> 关联：[tasks/m3.md](tasks/m3.md)、[orchestration.md](orchestration.md)、[ADR-0004](decisions/ADR-0004-hive-fixture.md)

## 1. 连接与配置

配置来自 `packs/movie-dw/engines/hive.yaml`，启动时由 `EngineRegistry` 写入 `engine_profile.config`：

| 项 | 值 |
|---|---|
| JDBC URL | `jdbc:hive2://localhost:10000/movie_dw` |
| username / passwordRef | `spark` / `${HIVE_PASSWORD:}`（运行时解析环境变量或默认空） |
| demoMode | `live`（默认）/ `fixture` |
| timeoutMs / maxRows | 180000 / 10000（`QueryRequest` 的显式非零值优先） |
| 启动 | `docker compose -f docker/docker-compose.yml --profile hive up -d spark` |
| 形态 | 单机 Spark 3.5.1 Thrift Server，master `local[4]`，driver 2g，库 `movie_dw` |

- 代码：`backend/.../executor/hive/HiveQueryExecutor.java` + `HiveSql.java` + `HiveSchemaIntrospector.java`。
- 驱动：pom 增加 `org.apache.hive:hive-jdbc:3.1.3:standalone`（Hive 官方 shaded 客户端，exclude 全部传递依赖）。
  > 为什么不是 4.0.1：4.0.1 standalone 把 woodstox 类 relocate 到 `org.apache.hive.com.ctc...`，
  > 却保留了指向旧类名 `com.ctc.wstx.stax.WstxEventFactory` 的 `META-INF/services/javax.xml.stream.*`；
  > Hibernate 建 EntityManagerFactory 时 ServiceLoader 报 provider not found，整个 Spring 上下文起不来。
  > 3.1.3 standalone 的 service 条目与未 relocate 的 `com/ctc/wstx/stax/WstxEventFactory.class` 一致，
> 切换后上下文加载与全量测试通过（合并 `main` 后为 207 tests）；2026-12-22 已与 Docker `datatrust-spark`
> （Spark 3.5.1 Thrift Server）实测 10 条 live 查询全部通过（见 §4/§9）。
- 2026-12-11 M1 的环境冒烟（HiveServer2 可连、CREATE/INSERT/SELECT/DROP 返回 3/6）见 git 历史与
  `docs/ai4se/m1.md`。
- 2026-12-18 M3 live 验证：本机 PySpark 3.5.10 启动 `HiveThriftServer2`（`localhost:10000`，catalog 指向
  ETL `sample_dw` 副本），真实 Spring 上下文的 `HiveQueryExecutor` 用 Hive JDBC 3.1.3 执行 B01 返回
  `evidence=LIVE, rows=120, columns=[year, entity_count]`；`HiveSchemaIntrospector` 列出 `movie_dw` 的 10 张表。
  该次验证走本机 Spark master `local[4]`，**没有启动 Docker `datatrust-spark`**（`apache/spark:3.5.1`
  从当前镜像源拉取返回 403）。2026-12-22 已补齐镜像并启动 compose 的 `datatrust-spark`，
  sample 装载后运行 #13 的 10 条 Hive 查询全部 `LIVE / PASS`（见 §4/§9）。

## 2. 查询范围（10 条）

B01、B02、B03、B04、B05、B06、B07、B08、B09、B11（`packs/movie-dw/suite.yaml` 的 hive 实现）。

十条 `.sql` 已交付到 `packs/movie-dw/queries/hive/`，来自 ETL R3 已 golden match 的
`warehouse/distributed/queries/*.sql`（等价移植，保留 `movie_dw.` 限定；头部注释已改为 DataTrust 口径）。

### 2.1 命名参数 `{name}`

Hive SQL 使用 `{name}` 占位符（与 ETL R3 Spark SQL 一致），由 `HiveQueryExecutor` 的
`HiveSql.render` 按参数类型安全渲染，**不接受原始字符串拼接**：

| 参数类型 | 渲染 |
|---|---|
| `Boolean` | `true` / `false` |
| 整数 / `BigDecimal` | 原样数字（`BigDecimal.toPlainString()`） |
| 有限浮点 | Java `toString`（如 `4.0`） |
| 字符串 | 单引号内转义 `\` 和 `'` |
| `null` 或 **缺省的占位符** | `NULL`（B06/B07 的 `person_id`、B08/B09 的 `genre_id` 等可选参数在 suite 里缺省） |
| 其他类型 / NaN / Infinity | 抛 `IllegalArgumentException` → 包装成 `QueryExecutionException` |

不支持的类型不会悄悄字符串化；渲染后的 SQL 还会经过只读校验。

## 3. 只读、超时、行数上限与错误

- **只读校验**（`HiveSql.readOnlySingleStatement`）：忽略注释/字符串里的分号与关键字；
  整条语句只能是 `SELECT` / `WITH` 开头，不允许分号后的第二条语句，不允许
  `INSERT/UPDATE/DELETE/DROP/ALTER/CREATE/TRUNCATE/MERGE/...` 等动词，允许尾部分号并去掉。
  Hive JDBC 没有可靠的 connection readOnly 开关，所以在执行前做硬校验；`setReadOnly(true)`
  仍尝试调用并在不支持时忽略。
- **超时**：尝试 `Statement.setQueryTimeout(seconds)`；另外用守护调度线程在 `timeoutMs` 到点执行
  `Statement.cancel()` 并置超时标志。SQLException 到达时若已触发取消，错误消息为
  `Hive 查询超时（N ms）：...`，否则为 `Hive 查询失败：...`；统一抛 `QueryExecutionException`
  （带 caseId、engine=HIVE，保留 cause）。
  > 已知限制：SPI 没有 cancel 接口；JDBC 驱动对 `cancel()`/interrupt 的响应速度取决于驱动。
- **行数上限**：循环读最多 `maxRows` 行；读满后再看一眼 `next()` 判断 `truncated=true`，不报错。
- **值归一化**：`BigDecimal`、Number、Boolean、String 原样返回；`java.sql.Timestamp/Date/Time`
  转 ISO 文本；`byte[]` 按 UTF-8；`Clob` 取字符串。数值容差/字符串比较由 M2 的比较层负责，执行器不做。
- **证据来源**：live 路径返回 `QueryResult.evidenceSource=LIVE`；fixture 路径返回 `RECORDED`。
- **结构自省**：`HiveSchemaIntrospector` 走 JDBC `DatabaseMetaData.getTables/getColumns`
  读 `movie_dw` 的表、列、类型、nullable；Hive 没有主键元数据，`primaryKey` 返回空列表。

## 4. 本轮实测的边界（重要）

| 项 | 状态 |
|---|---|
| 10 条 Hive SQL 的文件、占位符、列数与 `suite.yaml`/golden 对齐 | ✅ 见 `scripts/validate_pack.py` |
| 用**真实 Spark 3.5.10** 在 `20261202-sample` 数据上执行这 10 个 SQL 文件（等价副本）并与 golden 逐行比较 | ✅ **10/10 goldenMatch=True**，见 §5 |
| recorded fixtures 落盘（带 recordedAt/engineVersion/queryHash） | ✅ 10 个，`packs/movie-dw/fixtures/recorded/{B01..B11}-hive.json` |
| `FixtureQueryExecutor` 回放 → `RECORDED`，hash/元数据校验 | ✅ 单测 + fixture 资产测试 |
| Java `HiveQueryExecutor` 的 SQL 渲染/截断/只读/超时/fixture 分派 | ✅ 单测（JDBC 用 Mockito 替身） |
| **`jdbc:hive2://localhost:10000` live 端到端**（Java → HiveServer2 → movie_dw） | ✅ 本机 PySpark 3.5.10 `HiveThriftServer2` 验证 B01；2026-12-22 Docker `datatrust-spark`（Spark 3.5.1）+ sample 装载后，真实运行 #13 的 10 条 Hive 查询全部 `LIVE` / `PASS` |
| `docker/hive/load_sample.ps1` + DDL 装 sample 到 `datatrust-spark` | ✅ 2026-12-22 实测通过（10 张表 / 178 分区；`entity=5000`、`review=63740`） |

> 结论口径：**10 条 SQL 在真实 Spark 上 golden match、录制了真实 fixture、Docker `datatrust-spark` 上 10 条 live 全部通过**均已验证。

## 5. 真实录制过程（可复核）

- 环境：Windows 本机，`pyspark 3.5.10`，Java 21，Python 3.10，`local[4]`。
- 数据：ETL 项目 `warehouse/distributed/data/sample_dw/movie_dw.db`（`20261202-sample`，10 表；
  复制到工作目录后重建了指向副本的 metastore/Derby LOCATION；**未改 ETL 仓库或 golden**）。
- 方法：DataTrust 的 10 个 Hive SQL 原文 → `{name}` 参数按 suite 默认值渲染 → Spark SQL 执行 →
  行结果 + 元数据写入 `packs/movie-dw/fixtures/recorded/{caseId}-hive.json`。
- 结果（每条的 `goldenMatch=True`，行数=golden rowCount）：

| case | rows | elapsedMs（本次 local 录制） | case | rows | elapsedMs |
|---|---:|---:|---|---:|---:|
| B01 | 120 | 2641 | B06 | 1 | 610 |
| B02 | 15 | 3072 | B07 | 2 | 687 |
| B03 | 12 | 1370 | B08 | 25 | 571 |
| B04 | 7 | 1376 | B09 | 20 | 930 |
| B05 | 7 | 1763 | B11 | 20 | 1555 |

> elapsedMs 是本机 local 录制的实际耗时，不是基准/性能结论；录制数据全量版与优化实验见 ETL R3 文档。
> fixture 的 `queryHash` 是 SQL 原文（CRLF→LF）的 SHA-256，前缀 `sha256:`；SQL 修改后必须重录，
> 否则 `FixtureQueryExecutor` 会判过期（ERROR）。

未在 DSH 沙箱下直接让 Spark 经 Hadoop `RawLocalFileSystem` 读 Parquet：本环境的
`NativeIO.Windows.access` 对工作区目录返回拒绝，曾在放宽该次命令权限后使用 ETL 已验收的
DDL + 本地 Hive catalog 完成上述 10 条录制。

## 6. 方言与坑（会真实改变结果）

| 用例 | SQLite/参考写法 | Hive/Spark 上的问题 | 处理 |
|---|---|---|---|
| B02 均分 | `ROUND(AVG(rating),3)` | Spark `avg()` 返回 double；与 PG numeric 精确值差 1e-15 级 | 比较层 tolerance=1e-6 兜住；golden match 实测 |
| B03 季度 | `(month+2)/3` 整数除法 | Spark `/` 返回 double，`period` 变 `2010-Q1.333` | SQL 用 `CAST(... AS INT)`（ETL 已修）；`granularity` 用长度判断规避解析坑 |
| B03 补 0 | SQLite `WITH RECURSIVE` | Spark 不支持该递归生成方式 | 用 `sequence()/explode()` + 整数偏移生成完整周期再 LEFT JOIN |
| B04 周几 | `((strftime('%w')+6)%7)+1` | Spark `dayofweek()` 周日=1、周一=2… | `((dayofweek(d)+5)%7)+1` → 周一=1…周日=7，固定 7 行 |
| B06/B07 参数 | `:person_id` 等可缺省 | suite 只给 `person_name`；缺键若留占位符会语法错误 | 缺省占位符渲染为 `NULL`，用 `IS NULL` 分支 |
| B07 ordering | SQLite `NOT GLOB '*[^0-9]*'` | Spark 无 GLOB | `RLIKE '^[0-9]+$'` + `CAST AS INT` |
| B09 布尔/类型 | `:strict = 0` | Hive 布尔无 0/1 隐式等价；`string` join `bigint` 隐式转换风险 | 布尔渲染 true/false；`NOT {strict} OR ...`；沿用 ETL 已验证 SQL |
| 分区裁剪 | 按 `review_date` 过滤 | 函数过滤无法下推 | 直接比较 `review_year`（与 ETL 优化一致） |

## 7. 演示策略与证据来源

1. **默认 live**：`--profile hive` 起单机 Spark，后端连 `jdbc:hive2://localhost:10000/movie_dw`；
   用 `powershell -ExecutionPolicy Bypass -File scripts/bootstrap_demo.ps1 -EtlRepo <ETL 仓库>` 一键起容器并装载 sample（或按 `docker/hive/README.md` 分步执行；页面「数据集与契约」→「装载数据」执行的是同一个 `packs/movie-dw/bootstrap.yaml` 的 `hive` 步骤，底层为通用 `scripts/loaders/hive_load.ps1`）。
2. **离线回放**：把 `packs/movie-dw/engines/hive.yaml` 的 `demoMode` 改为 `fixture`
   （或运行时覆盖配置），`HiveQueryExecutor` 委托 `FixtureQueryExecutor` 回放 10 个 recorded JSON。
3. 不承诺现场性能对比；`elapsedMs` 在 fixture 中只是录制时耗时。

| 情况 | `evidence_source` | 能否作为验收证据 |
|---|---|---|
| 现场连 Hive/Spark 执行 | `LIVE` | ✅ |
| 回放真实录制 fixture | `RECORDED` | ✅（Gate 最多 WARN，`warnOnFixtureOnly: true`） |
| 手写/从 golden 复制的 dev fixture（`SYNTHETIC`） | `SYNTHETIC` | ❌ 直接 BLOCK；`dev/` 不参与验收回放 |
| fixture 缺失 | `SKIPPED` 结果（不算已执行证据） | 不影响其他实现项的落库 |

## 8. 验证命令

```bash
python -X utf8 -B scripts/validate_pack.py
# 期望 OK: ... 17 cases, 33 implementations (hive 10 / neo4j 12 / postgres 11), 19 golden, 10 recorded fixtures, 0 dev fixtures, 24 rules, 3 bootstrap steps

mvn -f backend/pom.xml -Dtest='Hive*Test,Fixture*Test,Run*Test,OrchestratorAutoConfigurationTest' test
```

`validate_pack.py` 是 `check_pack.py movie-dw` 的薄封装；`check_pack.py <pack-id>` 可校验任意 pack（不写死 pack 名或用例数）。

单测覆盖：参数渲染/转义/null、只读校验（SELECT/WITH 通过，DML/DDL/多语句拒绝）、JDBC 值到
LIVE QueryResult、maxRows 截断、SQLException 包装、超时 cancel、demoMode=fixture 分派、
recorded fixture 回放（RECORDED / 缺失 → FixtureMissingException / dev 拒绝 / queryHash 过期拒绝）。
真实 Spark 录制结果见 §5。

## 9. 待办 / 未验证清单

- [x] `HiveQueryExecutor` live 连本机 PySpark `HiveThriftServer2`（localhost:10000），B01 返回 `LIVE`/120 行；
  `HiveSchemaIntrospector` 通过真实 JDBC metadata 列出 10 张表（2026-12-18）。
- [x] 起 Docker `datatrust-spark` 容器，跑 `docker/hive/load_sample.ps1`（2026-12-22 本机镜像已有
  `apache/spark:3.5.1`；compose 的 `spark` 服务挂命名卷 `datatrust_sparkdata:/tmp/spark-warehouse`）。
- [x] ~~Hive JDBC standalone 4.0.1~~：4.0.1 的 StAX service 条目指向不存在的 provider，已换
  **3.1.3 standalone**（service 条目与类名一致）；切换后 Spring 上下文正常、全量测试通过（合并 `main` 后为 207 tests）。
  2026-12-22 已与 Docker `datatrust-spark`（Spark 3.5.1 Thrift Server）实测 10 条 live 通过。
- [x] `docker/hive/load_sample.ps1` 的 `docker cp .` 与 beeline 参数在真 Docker 上复核（2026-12-22）：
  已修两处问题——beeline 连接不带 `/movie_dw`（先建库再建表）、`docker cp` 后 root `chown spark:spark`（否则重跑时 `rm -rf` Permission denied）。
- [x] 通用化（P0，`1efad3c`）：DDL 移到 `packs/movie-dw/bootstrap/hive_ddl.sql`；装载逻辑移到
  `scripts/loaders/hive_load.ps1`（表名/容器/库名/DDL/parquet 目录/可选导出脚本全部参数化，按 `col=value`
  目录段自动发现分区）；`docker/hive/load_sample.ps1` 保留为兼容薄封装；`scripts/bootstrap_pack.ps1 -Pack movie-dw`
  的 `hive` 步骤真实跑通（10 表 / 178 分区，行数正确）。

## 相关

- [查询目录](../packs/movie-dw/queries/hive/README.md)
- [fixture 执行器](../backend/src/main/java/com/example/datatrust/executor/fixture/README.md)
- [任务卡](tasks/m3.md) ｜ [编排文档](orchestration.md) ｜ [决策 ADR-0004](decisions/ADR-0004-hive-fixture.md)
