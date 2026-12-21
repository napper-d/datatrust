# docker/hive — Hive/Spark 装载（M3）

> Owner：M3 ｜ 状态：**脚本已交付；本机 Docker Desktop 已可用，但 `apache/spark:3.5.1` 镜像从当前镜像源拉取返回 403，`datatrust-spark` 容器与装载脚本尚未实测**。
> 现有 compose 的 `spark` 服务（`--profile hive`）由 M1 在本机验证过 HiveServer2 冒烟（见
> [docs/engine-hive.md](../../docs/engine-hive.md)）。本目录的脚本是在该服务之上补的**抽样库装载**。
> 2026-12-18 的 Hive live 验证走的是本机 PySpark HiveThriftServer2（B01 `LIVE`、120 行；SchemaIntrospector 10 表），不是 Docker `datatrust-spark`。

## 为什么需要它

DataTrust 验收的 golden 是 `20261202-sample`，对应 `movie_dw_sample` 数据；
`packs/movie-dw/engines/hive.yaml` 指向 `jdbc:hive2://localhost:10000/movie_dw`。
`datatrust-spark` 容器刚启动时是空库，需要把 ETL R3 的 sample Parquet 放进去建表。

**不要拿全量 `movie_dw` 跑验收**（计数类 golden 会全部 mismatch）；只用
`warehouse/distributed/data/sample_dw/movie_dw.db`（10 张表，约 54 MB，未入本仓库）。

## 文件

| 文件 | 内容 |
|---|---|
| `01_create_tables.sql` | Hive/Spark 兼容外部表 DDL，来自 ETL R3 `warehouse/distributed/ddl/01_create_tables.sql`；`__DATA_ROOT__` 为数据根占位 |
| `load_sample.ps1` | 把本地 sample Parquet 复制进 `datatrust-spark`，替换 DDL 路径、生成显式 `ADD PARTITION`、`beeline` 执行并打印行数冒烟 |

## 用法（Windows PowerShell 7）

```powershell
# 1. 起 Spark Thrift Server（约 1 分钟，M1 已验证）
docker compose -f docker/docker-compose.yml --profile hive up -d spark
docker ps --filter name=datatrust-spark

# 2. 装 sample（ParquetDir 指向 ETL 项目的 sample_dw，不要全量）
pwsh docker/hive/load_sample.ps1 `
  -ParquetDir 'C:\dev\amazon-movie-warehouse\warehouse\distributed\data\sample_dw\movie_dw.db'

# 3. 冒烟（也可以直接 beeline）
docker exec datatrust-spark /opt/spark/bin/beeline `
  -u 'jdbc:hive2://localhost:10000/movie_dw' --silent=true `
  -e "SELECT COUNT(*) AS n FROM movie_dw.entity;"
```

预期行数（sample）：`entity = 5,000`、`review = 63,740`（与 `scripts/load_sample_pg.py` 的
PG sample 口径一致；完整 10 表行数见 ETL `warehouse/distributed/quality/counts.json` 的 sample 版）。

## 说明与限制

- `datatrust-spark` 的 `/tmp/spark-warehouse` 目前**没有挂 volume**：`docker compose down`/重建
  容器后需要重跑本脚本；已写入的 DDL 是幂等的（先 `DROP TABLE IF EXISTS` 再建），可以重复执行。
- `load_sample.ps1` 假定容器内有 `/opt/spark/bin/beeline`（`apache/spark:3.5.1` 镜像自带）。
- 本机 Docker 已可用，但镜像拉取受限，**未实际运行过本脚本**；有意声明的未验证项，不冒充已测。
  在正常 Docker Desktop 机器上首次运行，若 `beeline` 的参数或 `docker cp .` 语义有差异，
  按报错微调脚本即可（DDL 本身来自 ETL 已验证版本）。
- 数据只导入 `movie_dw`（hive.yaml 的 database）；不修改 ETL 项目任何文件。
