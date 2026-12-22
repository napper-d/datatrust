# docker/hive · Hive/Spark 抽样库装载

> Owner：M3 · 2026-12-22 更新
> 状态：**已在本机 Docker Desktop 实测通过**。`docker compose --profile hive up -d spark` 启动的 `datatrust-spark` 装载 sample 后，运行 #13 的 10 条 Hive 查询全部 `LIVE` / `PASS`。

## 为什么需要它

DataTrust 验收的 golden 来自 `20261202-sample`，对应 `movie_dw_sample` 抽样数据。
`packs/movie-dw/engines/hive.yaml` 指向 `jdbc:hive2://localhost:10000/movie_dw`。
`datatrust-spark` 容器刚启动时是空库，需要把 sample Parquet 放进去并注册 10 张外部表。

**不要拿全量 `movie_dw` 跑验收**（计数类 golden 会全部 mismatch）；只用 sample 数据（10 张表，约 48 MB，未入本仓库）。

## 文件

| 文件 | 内容 |
|---|---|
| [`packs/movie-dw/bootstrap/hive_ddl.sql`](../../packs/movie-dw/bootstrap/hive_ddl.sql) | Hive/Spark 兼容外部表 DDL，来自 ETL R3 `warehouse/distributed/ddl/01_create_tables.sql`；`__DATA_ROOT__` / `__DATABASE__` 为占位符（P0 起从 `docker/hive/` 迁入 pack） |
| [`scripts/loaders/hive_load.ps1`](../../scripts/loaders/hive_load.ps1) | **通用 Hive/Spark loader**（P0）：参数 `-ParquetDir` `-DdlFile` `-Container` `-JdbcUrl` `-Database` `-ContainerRoot` `-Tables` `-Sqlite` `-ExportScript` `-ExportPython` `-ForceExport`；把 Parquet 复制到容器、替换 DDL 占位符、按 `col=value` 目录自动发现分区生成 `ADD PARTITION`、用容器内 `beeline` 执行并打印行数冒烟 |
| [`docker/hive/load_sample.ps1`](load_sample.ps1) | 兼容薄封装：把默认值（`movie_dw` 库、10 张表、`packs/movie-dw/bootstrap/hive_ddl.sql`）转发给 `scripts/loaders/hive_load.ps1` |

装载步骤也写在 [`packs/movie-dw/bootstrap.yaml`](../../packs/movie-dw/bootstrap.yaml) 的 `hive` 步骤里：
`scripts/run_bootstrap.py --pack movie-dw --steps hive`（页面「装载数据」勾选 `hive` 是同一件事）。

## 数据从哪来

sample Parquet 是生成物，不在任何仓库里。ETL 仓库的 `sample.sqlite` 可以重新导出它（只读 `sample.sqlite`，不改 ETL 仓库）：

```powershell
$env:ETL_REPO = 'D:\path\to\amazon-movie-warehouse'
$etlPy = Join-Path $env:ETL_REPO '.venv\Scripts\python.exe'   # 或任意装了 pyarrow 的 python
& $etlPy -X utf8 -B (Join-Path $env:ETL_REPO 'warehouse\distributed\load\export_parquet.py') `
  --source (Join-Path $env:ETL_REPO 'data\sample.sqlite') `
  --output (Join-Path $env:ETL_REPO 'warehouse\distributed\data\sample_dw\movie_dw.db')
```

输出 10 张表：`genre_dim`、`product`、`review`、`entity`、`entity_product`、`product_genre`、`entity_genre`、`person`、`person_alias`、`entity_person`。
`review` 有 171 个月分区、`product` 有 7 个 `v8_class` 分区，共 178 个 `ADD PARTITION`。
`scripts/bootstrap_demo.ps1` 会在需要时自动完成这一步。

## 用法（Windows PowerShell）

```powershell
# 1. 起 Spark Thrift Server（约 40–60 秒；--profile hive）
docker compose -f docker/docker-compose.yml --profile hive up -d spark
# 等健康检查通过
docker inspect -f '{{.State.Health.Status}}' datatrust-spark

# 2. 装载 sample（ParquetDir 指向 sample_dw，不要用全量）
#    兼容薄封装（默认 movie_dw / 10 表 / packs/movie-dw/bootstrap/hive_ddl.sql）：
powershell -ExecutionPolicy Bypass -File docker/hive/load_sample.ps1 `
  -ParquetDir "$env:ETL_REPO\warehouse\distributed\data\sample_dw\movie_dw.db"
#    或直接调用通用 loader（自定义库/表/DDL 时）：
powershell -ExecutionPolicy Bypass -File scripts/loaders/hive_load.ps1 `
  -ParquetDir "$env:ETL_REPO\warehouse\distributed\data\sample_dw\movie_dw.db" `
  -DdlFile packs/movie-dw/bootstrap/hive_ddl.sql -Database movie_dw `
  -Tables genre_dim,product,review,entity,entity_product,product_genre,entity_genre,person,person_alias,entity_person

# 3. 冒烟（也可以直接 beeline）
docker exec datatrust-spark /opt/spark/bin/beeline `
  -u 'jdbc:hive2://localhost:10000/movie_dw' --silent=true `
  -e "SELECT COUNT(*) AS n FROM movie_dw.entity;"
```

预期行数（sample）：`entity = 5,000`、`review = 63,740`（与 `scripts/load_sample_pg.py` 的 PG sample 口径一致；脚本第 4 步会打印）。

## 说明与限制

- `/tmp/spark-warehouse` 挂在命名卷 `datatrust_sparkdata` 上：`docker compose down` 后重新 `up` 不用重装；`docker compose down -v` 会清空，需要重跑 `load_sample.ps1`（或 `run_bootstrap.py --pack movie-dw --steps hive`）。
- `hive_load.ps1` 以默认库（不带 `/movie_dw`）连接 HiveServer2 执行 DDL（先建库再建表）；`docker cp` 后用 root `chown` 给 `spark(185)`，否则重跑时 `rm -rf` 会 Permission denied。表清单为空时按 `ParquetDir` 下含 `*.parquet` 的子目录自动发现；显式 `-Tables` 时按给定顺序冒烟。
- 数据只导入 `movie_dw`（`hive.yaml` 的 database）；不修改 ETL 项目任何文件。
- 如果现场没有启动 Spark：把 `packs/movie-dw/engines/hive.yaml` 的 `demoMode` 改为 `fixture` 可回放 `fixtures/recorded/`（证据为 `RECORDED`，Gate 最多 `WARN`）。
