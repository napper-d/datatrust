# docker/neo4j · Neo4j 抽样图装载

> 2026-12-22 新增。把 ETL 的 sample 图 CSV 导入 **compose 管理的** `datatrust-neo4j` 数据卷 `datatrust_neo4jdata`。

## 数据源

ETL 仓库 `warehouse/graph/output/sample/`（由 `sample.sqlite` 导出，非本仓库文件）。脚本只读取其中 9 个 CSV，与 `Neo4jSampleIT` 验证过的集合一致：

- 节点：`Entity`、`Product`、`Genre`、`Person`、`Reviewer`
- 关系：`BELONGS_TO`、`HAS_GENRE`、`REVIEWED`、`credits.csv`（`:TYPE` 列区分 `DIRECTED` / `ACTED_IN`）

导入规模：94,790 节点 / 141,163 关系（Product 10,228、Entity 5,000、Genre 27、Person 34,817、Reviewer 44,718），与 `20261202-sample` golden 同源。

## 用法

装载步骤也写在 [`packs/movie-dw/bootstrap.yaml`](../../packs/movie-dw/bootstrap.yaml) 的 `neo4j` 步骤里：
`scripts/run_bootstrap.py --pack movie-dw --steps neo4j`（页面「装载数据」勾选 `neo4j` 是同一件事）。

```powershell
# 在 DataTrust 仓库根目录；先让 compose 创建好容器与卷
docker compose -f docker/docker-compose.yml up -d neo4j

# 兼容薄封装（默认 movie-dw 的 9 个文件）
powershell -ExecutionPolicy Bypass -File docker/neo4j/load_sample.ps1 `
  -CsvDir 'D:\path\to\amazon-movie-warehouse\warehouse\graph\output\sample'

# 或直接调用通用 loader（节点/关系文件可省略：按 CSV 表头自动识别）
powershell -ExecutionPolicy Bypass -File scripts/loaders/neo4j_load.ps1 `
  -CsvDir 'D:\path\to\amazon-movie-warehouse\warehouse\graph\output\sample' `
  -Nodes Entity,Product,Genre,Person,Reviewer -Rels BELONGS_TO,HAS_GENRE,REVIEWED,credits
```

通用 loader 参数：`-CsvDir` `-Container` `-Volume` `-Image` `-Password` `-Nodes` `-Rels` `-IdType`。
未给 `Nodes`/`Rels` 时按 CSV 表头自动识别（含 `:TYPE` 列的关系文件直接传裸文件，其余按 `<TYPE>=/sample/<file>.csv` 绑定）。

脚本步骤：

1. 若 `datatrust-neo4j` 在运行则先停止；
2. 用一次性 `neo4j:5.26-community` 容器挂载 `datatrust_neo4jdata:/data` 与 CSV 只读目录，执行 `neo4j-admin database import full neo4j --overwrite-destination=true ...`；
3. 启动 `datatrust-neo4j`，等待 `cypher-shell` 可用并打印各标签节点数。

## 注意

- `--overwrite-destination=true` 会**覆盖**卷里已有的 `neo4j` 数据库（例如之前手工导入的全量图）；验收只需要抽样图。全量图如需展示，可用同一脚本改指向 `output/full` 重新导入。
- 默认认证仍是 compose 的 `NEO4J_AUTH=neo4j/datatrust123`，与 `packs/movie-dw/engines/neo4j.yaml` 的 `password: ${DATATRUST_NEO4J_PASSWORD:datatrust123}` 占位符默认值一致（不再使用 Spring Boot 的 `spring.neo4j.*` 自动配置）。
- 重启 Docker Desktop 后，用 `docker compose -f docker/docker-compose.yml up -d` 拉起即可，不需要再手工 `docker run`。
- `scripts/bootstrap_demo.ps1` 已包含本步骤（通过 `scripts/bootstrap_pack.ps1 -Pack movie-dw` 执行 `packs/movie-dw/bootstrap.yaml` 的 `neo4j` 步骤）。
