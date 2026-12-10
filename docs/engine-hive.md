# Hive / Spark 引擎说明

> Owner：M3 ｜ 更新：2026-12-11 ｜ 状态：单机 Spark 3.5.1 **已验证可用**（HiveServer2 / Thrift，`localhost:10000`）

## 连接

- 目标库：`movie_dw`（Spark 中为 database，需由 M3 的装载脚本创建）
- 连接串：`jdbc:hive2://localhost:10000/movie_dw`
- 启动：`docker compose -f docker/docker-compose.yml --profile hive up -d spark`
- 形态：单机 `local[4]`，driver 2g，`spark.sql.warehouse.dir=/tmp/spark-warehouse`
- 演示模式：`live`（默认，容器可用）/ `fixture`（离线回放）
- 决策背景：[ADR-0004](decisions/ADR-0004-hive-fixture.md)

> 2026-12-11 实测：容器启动约 1 分钟，空闲内存约 800 MiB；`CREATE TABLE` → `INSERT` → `SELECT count(*), sum()` 返回 `3 / 6`；宿主机到 `127.0.0.1:10000` 可连通。

## 查询范围（10 条）

B01、B02、B03、B04、B05、B06、B07、B08、B09、B11。

## 单机就够：差异来自方言，不来自分布式

本项目要验证的是**查询语义**是否一致，不是集群性能。因此：

- **单机 Hive（local metastore + 本地文件系统）或 Spark local 模式完全够用。**
- 分片、分桶、广播 join、CBO 只影响**执行计划与耗时**，不影响本项目 33 条查询的**结果语义**。
- 所以不要为了“像生产”去搭集群；单机跑通一次，就能拿到合法的 `LIVE` / `RECORDED` 证据。

单机模式唯一削弱的是**性能对比**的代表性，这一项本来就不写进硬承诺。

## 方言与坑（会真实改变结果，不是理论差异）

| 用例 | SQLite 参考写法 | Hive 上的问题 | 后果 |
|---|---|---|---|
| B02 均分 | `ROUND(AVG(rating), 3)`，`rating` 是 REAL | Hive `avg()` 返回 `double`；PG 若列为 `numeric` 则返回精确十进制 | 同一条数据 PG 得 `4.300`，Hive 得 `4.3000000000000007`；精确比较会误报，比较层必须带容差 |
| B03 季度 | `(month + 2) / 3` 是整数除法 | Hive 的 `/` 返回 `double`，`(2+2)/3 = 1.333...` | 必须 `CAST(... AS INT)` 或 `floor()`，否则 `period` 变成 `2010-Q1.333` |
| B04 周几 | `((strftime('%w') + 6) % 7) + 1`，SQLite 里周日=0 | Hive `dayofweek()` 是 1=周日…7=周六；`date_format(d,'u')` 才是 1=周一…7=周日 | 用错函数会让 7 行**整体错位一天**，且行数仍然正确，很难一眼看出 |
| B03/B04 补 0 | `WITH RECURSIVE` 生成完整周期 | 多数 Hive 版本不支持 `WITH RECURSIVE` | 需要改成显式 `UNION ALL` 序列或数字表 |
| B09 布尔参数 | `:strict = 0` | Hive 用 `boolean`，没有 `0/1` 隐式等价 | 参数绑定与 SQL 写法都要改 |
| B09 关联键 | `person_id` 在 SQLite 是 TEXT | Hive 中 `string` 与 `bigint` join 的隐式转换规则不同 | 类型不一致时可能静默丢行 |

这些差异在单机模式下**一模一样存在**，因为它们是解析器、类型系统和函数集的问题，与是否分布式无关。

## 演示策略

1. 默认 **live**：`--profile hive` 启动单机 Spark，后端连 `jdbc:hive2://localhost:10000/movie_dw`。
2. 离线时回放 `packs/movie-dw/fixtures/recorded/` 下由真实执行录制的 `{caseId}-hive.json`。
3. 不承诺现场性能对比；性能数字标注来源与数据版本。

## 证据来源

| 情况 | `evidence_source` | 能否作为验收证据 |
|---|---|---|
| 现场连 Hive/Spark 执行 | `LIVE` | ✅ |
| 在真实 Hive/Spark 上跑过并录下 fixture | `RECORDED` | ✅ |
| 从 golden 复制的 fixture | `SYNTHETIC` | ❌ 只能用于开发 |

- 仓库里**不再保留**从 golden 复制的整份结果文件；`fixtures/recorded/` 在第一份真实录制产生前为空。
- 环境已验证可用，Hive 的 10 条按 `LIVE` / `RECORDED` 进入验收运行，不再预设 `SKIPPED`。

## 验证

```bash
# 启动单机 Spark + HiveServer2
docker compose -f docker/docker-compose.yml --profile hive up -d spark
docker ps --filter name=datatrust-spark

# 冒烟：建表、写入、聚合、删表
docker exec datatrust-spark /opt/spark/bin/beeline \
  -u "jdbc:hive2://localhost:10000" --silent=true \
  -e "CREATE TABLE dt_smoke (a INT); INSERT INTO dt_smoke VALUES (1),(2),(3);
      SELECT count(*) AS rows, sum(a) AS total FROM dt_smoke; DROP TABLE dt_smoke;"
```

预期：`rows=3`、`total=6`。

## 待办

- [x] **环境结论（2026-12-11）**：本机 Docker 可起单机 Spark 3.5.1，HiveServer2 可用，无需集群。
- [ ] 补全 10 条 SQL 与限制说明。
- [ ] Hive DDL 与 SQLite → Parquet 装载脚本（可重复执行）。
- [ ] 在 `movie_dw` 上跑 B01/B02，录制 fixture，带 `recordedAt`、`engineVersion`、`queryHash`。
- [ ] 与 PG 的差异（NULL、日期、精度）逐条记录。

## 相关

- [查询目录](../packs/movie-dw/queries/hive/README.md)
- [fixture 执行器](../backend/src/main/java/com/example/datatrust/executor/fixture/README.md)
- [测试策略](testing.md)
