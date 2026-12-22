# docker · 本地基础设施

> Owner：**M3**（Compose 骨架与 `--profile hive` Spark 最初由 M1 搭建；抽样数据装载脚本见 `hive/` 与 `neo4j/`）

## 服务

| 服务 | 镜像 | 容器名 | 端口 | 数据卷 | 用途 |
|---|---|---|---|---|---|
| `postgres` | `postgres:16-alpine` | `datatrust-postgres` | 5432 | `datatrust_pgdata` | 元数据库 `datatrust` + 目标库 `movie_dw_sample` |
| `neo4j` | `neo4j:5.26-community` | `datatrust-neo4j` | 7474 / 7687 | `datatrust_neo4jdata` | 图目标库（验收用抽样图，由 `packs/movie-dw/bootstrap.yaml` 的 `neo4j` 步骤装载） |
| `activemq` | `apache/activemq-classic:6.1.4` | `datatrust-activemq` | 61616 / 8161 | `datatrust_activemqdata` | JMS（可选；本地默认内嵌 broker） |
| `spark` | `apache/spark:3.5.1` | `datatrust-spark` | 10000 / 4040 | `datatrust_sparkdata` | 目标数仓（Hive 方言 + HiveServer2），`--profile hive` |
| `backend` | 本地构建 | `datatrust-backend` | 8080 | — | 可选，`--profile full` |

> 验收运行必须连**抽样数据**（`20261202-sample`）：PostgreSQL 用 `movie_dw_sample`，Neo4j 用抽样图，Spark/Hive 用 sample Parquet。
> 全量 `movie_dw` 只用于展示，不能跑验收（计数类 golden 会全部误报不一致）。

## 一键装载抽样数据（推荐）

前提：本机有 Docker Desktop、Python 3，以及 ETL 仓库检出（至少包含 `data/sample.sqlite` 与 `warehouse/graph/output/sample/` 的 CSV；若需要从 `sample.sqlite` 重新生成 sample Parquet，还需要 ETL 的 `.venv` 里有 `pyarrow`，或 PATH 上的 Python 有 `pyarrow`）。

在 DataTrust 仓库根目录执行：

```powershell
powershell -ExecutionPolicy Bypass -File scripts/bootstrap_demo.ps1 `
  -EtlRepo 'D:\path\to\amazon-movie-warehouse'
```

脚本会依次：

1. `docker compose -f docker/docker-compose.yml up -d postgres neo4j activemq` 并等健康检查通过（需要 Hive 时 `--profile hive up -d spark`）；
2. 调用 `scripts/bootstrap_pack.ps1 -Pack movie-dw -DataDir <ETL 仓库> -EtlRepo <ETL 仓库>`，即 `scripts/run_bootstrap.py` 按 [`packs/movie-dw/bootstrap.yaml`](../packs/movie-dw/bootstrap.yaml) 顺序执行：
   - `postgres`：`scripts/loaders/pg_load.py` 重建 `movie_dw_sample`（`packs/movie-dw/bootstrap/schema.sql` + `derived.sql`）；
   - `neo4j`：`scripts/loaders/neo4j_load.ps1` 用 `neo4j-admin` 导入抽样图 CSV 到 compose 管理的 `datatrust-neo4j`（卷 `datatrust_neo4jdata`）；
   - `hive`：`scripts/loaders/hive_load.ps1` 必要时从 `sample.sqlite` 导出 sample Parquet（到本仓库 `tmp/sample_dw/`，已 gitignore），再用 `packs/movie-dw/bootstrap/hive_ddl.sql` 注册 10 张表与 178 个分区。

也可以分步执行：`python -X utf8 -B scripts/run_bootstrap.py --pack movie-dw --data-dir <目录> --steps postgres`；
或直接在页面「数据集与契约」→「装载数据」里选择目录、勾选步骤、一键装载（后端执行同一个 `run_bootstrap.py`）。
loader 细节见 `docker/hive/README.md`、`docker/neo4j/README.md` 与 [`docs/extending.md`](../docs/extending.md) §3.3。
**不要再手工 `docker run` 一个独立容器来提供 Neo4j 或 Hive**：所有服务都由 compose 管理，数据在命名卷里。

## 常用命令

```bash
# 只起基础设施（开发默认）
docker compose -f docker/docker-compose.yml up -d postgres neo4j activemq

# 需要 Hive 时再起单机 Spark（HiveServer2 监听 10000）
docker compose -f docker/docker-compose.yml --profile hive up -d spark

# 查看状态 / 日志
docker compose -f docker/docker-compose.yml ps
docker compose -f docker/docker-compose.yml logs -f postgres

# 连元数据库 / 目标库
docker exec -it datatrust-postgres psql -U datatrust -d datatrust
docker exec -it datatrust-postgres psql -U datatrust -d movie_dw_sample

# 起全套（含 backend）
docker compose -f docker/docker-compose.yml --profile full up -d --build

# 停止（保留卷）；清空数据需 down -v（之后要重新跑 bootstrap）
docker compose -f docker/docker-compose.yml down
```

## 初始化和数据卷

- `initdb/01-databases.sql` 只在 **首次创建卷** 时执行，只创建全量库 `movie_dw`。
- 验收用的 `movie_dw_sample`、Neo4j 抽样图、Spark sample 表都不在镜像里，也不进 Git；由 `scripts/bootstrap_demo.ps1`（或 `scripts/bootstrap_pack.ps1` / 页面一键装载）按 `packs/movie-dw/bootstrap.yaml` 装载。
- `spark` 的 `/tmp/spark-warehouse` 挂在命名卷 `datatrust_sparkdata` 上：`docker compose down` 不会丢数据；`down -v` 会清空，需要重跑 `hive` 步骤（`run_bootstrap.py --pack movie-dw --steps hive` 或页面勾选 `hive`）。
- 卷名：`datatrust_pgdata`、`datatrust_neo4jdata`、`datatrust_activemqdata`、`datatrust_sparkdata`。

## 端口冲突

复制 `.env.example` 为 `.env`，修改：

```bash
POSTGRES_PORT=55432
NEO4J_HTTP_PORT=7475
ACTIVEMQ_OPENWIRE_PORT=61617
```

后端用环境变量覆盖（Neo4j 地址/密码由 `packs/movie-dw/engines/neo4j.yaml` 的 `${DATATRUST_NEO4J_*:默认值}` 占位符解析）：

```bash
DATATRUST_DB_URL=jdbc:postgresql://localhost:55432/datatrust \
DATATRUST_BROKER_URL=tcp://localhost:61617 \
DATATRUST_NEO4J_URI=bolt://localhost:7687 \
DATATRUST_NEO4J_PASSWORD=datatrust123 \
mvn -f backend/pom.xml spring-boot:run
```

## 说明

- 现场演示可同时用 PostgreSQL + Neo4j 抽样图 + 单机 Spark（`--profile hive`）跑全 LIVE；Hive 查询也可把 `engines/hive.yaml` 的 `demoMode` 改为 `fixture` 回放 `fixtures/recorded/`。
- Spark 只跑 `local[4]` + 2g driver，用于验证查询语义，不做集群/性能叙事。
- ActiveMQ 控制台：<http://localhost:8161>（`admin` / `admin`）。
- 本机 Docker Desktop 的 registry mirrors、ETL 的 `.venv` 属于机器本地环境，不进仓库；仓库只依赖标准镜像和上面这些脚本。
