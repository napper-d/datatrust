# 运行手册

> Owner：M3 ｜ 更新：2026-12-22（P0：通用 loader + `bootstrap.yaml` + 页面一键装载）

## 1. 前置条件

| 工具 | 版本 | 检查 |
|---|---|---|
| JDK | 21 | `java -version` |
| Maven | 3.9+ | `mvn -v` |
| Node | 20+ | `node -v` |
| Docker | 24+ | `docker --version` |
| Python | 3.x | `python --version`（`scripts/` 下脚本只用标准库，不依赖 PyYAML） |
| PowerShell | 5.1+（Windows） | `powershell -v`（`hive`/`neo4j` loader、`bootstrap_pack.ps1`、原生目录对话框） |

## 2. 首次启动

```powershell
# 1) 一条命令起 compose 基础设施并装载三套同源抽样数据
#    （需要 ETL 仓库检出：data/sample.sqlite 与 warehouse/graph/output/sample/）
powershell -ExecutionPolicy Bypass -File scripts/bootstrap_demo.ps1 `
  -EtlRepo 'D:\path\to\amazon-movie-warehouse'

# 2) 等待健康
docker compose -f docker/docker-compose.yml ps

# 3) 后端（默认值已与 compose 对齐；需要容器 ActiveMQ 时再设下面两行）
# export DATATRUST_BROKER_URL=tcp://localhost:61616
# export DATATRUST_BROKER_IN_MEMORY=false
mvn -f backend/pom.xml spring-boot:run

# 4) 前端（另开终端）
cd frontend
npm install
npm run dev
```

`bootstrap_demo.ps1` 依次完成：起 `postgres`/`neo4j`/`activemq`（需要 Hive 时 `--profile hive` 起 `datatrust-spark`）
并等健康检查通过 → 调用 `scripts/bootstrap_pack.ps1 -Pack movie-dw -DataDir <ETL 仓库> -EtlRepo <ETL 仓库>`。
`bootstrap_pack.ps1` 只是 `scripts/run_bootstrap.py` 的封装：读取 `packs/movie-dw/bootstrap.yaml`，
按步骤调用通用 loader —— `pg_load.py` 重建 `movie_dw_sample`（10 张基础表 + 3 张派生表）、
`neo4j_load.ps1` 用 `neo4j-admin` 全量导入抽样图 CSV 到 compose 管理的 `datatrust-neo4j`、
`hive_load.ps1` 必要时从 `sample.sqlite` 导出 sample Parquet（放本仓库 `tmp/sample_dw/`，已 gitignore）
并注册 10 张表与 178 个分区。所有容器与数据卷（含 `datatrust_sparkdata`）都由 compose 管理，
**不要再手工 `docker run` 独立容器**。

也可以不跑 `bootstrap_demo.ps1`：自己 `docker compose up -d` 后，在页面「数据集与契约」→ 对应 pack →
「装载数据」里填写/选择「数据目录（ETL 仓库根目录）」→ 勾选步骤 →「一键装载数据」。页面通过
`POST /api/packs/{id}/bootstrap` 异步执行同一个 `run_bootstrap.py`，并实时显示日志。
页面只保留一个数据目录输入框：该目录既是数据目录（含 `data/sample.sqlite`），也是 ETL 仓库根目录
（Hive 重导 parquet 时取 `export_parquet.py` 与 `.venv`）；接口仍分别接受 `dataDir` / `etlRepo`。
「选择目录」由后端在本机桌面弹出资源管理器风格的现代文件夹选择框（`scripts/native_dialog.ps1`，
`IFileOpenDialog` + `FOS_PICKFOLDERS`），所以后端要从交互式终端启动。

首次启动时 Flyway 会自动执行 `V1`–`V5` 五个迁移（基线 / 验收模型 / 4 态问题 / 证据来源 / 结果实际行）。

### 2.1 目标库数据

`movie_dw` 的数据**不在本仓库**。仓库只保留契约、golden 与回放数据。验收要求三套引擎数据**同源**（`20261202-sample`）：

| 引擎 | 验收数据 | 容器 / 卷 | 装载（`packs/movie-dw/bootstrap.yaml` 的步骤） |
|---|---|---|---|
| PostgreSQL | `movie_dw_sample`（product 10,228 / review 63,740） | `datatrust-postgres` | `postgres`：`scripts/loaders/pg_load.py`（`load_sample_pg.py` 为兼容薄封装） |
| Neo4j | 抽样图（94,790 节点 / 141,163 关系） | `datatrust-neo4j` / `datatrust_neo4jdata` | `neo4j`：`scripts/loaders/neo4j_load.ps1`（`docker/neo4j/load_sample.ps1` 为薄封装） |
| Spark / Hive | `movie_dw`（10 张表 / 178 分区；entity 5,000 / review 63,740） | `datatrust-spark` / `datatrust_sparkdata` | `hive`：`scripts/loaders/hive_load.ps1`（`docker/hive/load_sample.ps1` 为薄封装） |

> 全量 `movie_dw`（product 253,059 / review 1,916,021）只用于展示，不能跑验收（计数类 golden 会全部误报）。
> 19 份 golden 全部是 `20261202-sample`，从 `sample.sqlite` 生成；**golden 和被测数据必须同源**。

#### 一键装载（推荐）

```powershell
powershell -ExecutionPolicy Bypass -File scripts/bootstrap_demo.ps1 -EtlRepo 'D:\path\to\amazon-movie-warehouse'
```

也可以分步执行，或加 `-SkipPostgres` / `-SkipNeo4j` / `-SkipSpark` 只装某一个引擎；只跑某个 pack 的装载：

```powershell
powershell -ExecutionPolicy Bypass -File scripts/bootstrap_pack.ps1 `
  -Pack movie-dw -DataDir 'D:\path\to\amazon-movie-warehouse' -Steps postgres
python -X utf8 -B scripts/run_bootstrap.py --pack movie-dw --data-dir <目录> --dry-run   # 只打印将执行的命令
```

细节见 [`docker/README.md`](../docker/README.md)、[`docker/hive/README.md`](../docker/hive/README.md)、
[`docker/neo4j/README.md`](../docker/neo4j/README.md) 与 [`extending.md`](extending.md) §3.3。

#### 单独建 PostgreSQL `movie_dw_sample`

```bash
python scripts/load_sample_pg.py --sqlite "../数据存储与管理/final/data/sample.sqlite"
```

`load_sample_pg.py` 是 `scripts/loaders/pg_load.py` 的兼容薄封装，默认参数与 `bootstrap.yaml` 的 `postgres`
步骤一致：建库 → 按 `packs/movie-dw/bootstrap/schema.sql` 建 13 张表 → 装载 10 张基础表 →
按 `packs/movie-dw/bootstrap/derived.sql` 重算 3 张派生表（`entity_review_score` / `movie_review_year` /
`genre_entity_count`）→ 逐表核对行数。

- **库名守卫**：拒绝重建不以 `_sample` 结尾的库，防止误删全量 `movie_dw`。
- 重复执行会重建整库，不会产生重复数据。
- 已用 golden 反验：B01（基础表）、B02/B08/B11（三张派生表）逐行一致。

> `docker/initdb/01-databases.sql` 只建全量 `movie_dw`。`movie_dw_sample`、Neo4j 抽样图、Spark sample 表
> 都不在镜像里，也不进 Git；由上面的脚本装载。

#### 数据源

| 数据 | 大小 | 位置 | 用途 |
|---|---|---|---|
| 交付包 `电影数据集.sqlite` | 2.29 GiB | 组员云盘（见 ETL 项目 `data/DOWNLOAD.md`） | 全量基线 |
| 抽样库 `sample.sqlite` | 104 MiB | 不在任何仓库里（`*.sqlite` 被忽略）；在 ETL 项目本地 `data/sample.sqlite`，或向 R1 要 | golden 与验收 |
| 抽样图 CSV | — | ETL `warehouse/graph/output/sample/`（不入库） | Neo4j 装载 |
| 抽样 Parquet | — | 由 ETL `export_parquet.py` 从 `sample.sqlite` 导出到本仓库 `tmp/sample_dw/`（不入库） | Spark/Hive 装载 |

> **注意**：交付包是**全量**，不是抽样。用交付包建出来的库是 `movie_dw`（253,059 商品），
> 不能拿去跑验收。验收只需要上面那份 104 MiB 的 `sample.sqlite`，不需要下载 2.29 GiB。

> `sample.sqlite` 是生成物，`git clone` 之后本地没有。要么向 R1 要那份（认 sha256），
> 要么在 ETL 仓库用 `python scripts/make_sample.py` 生成——前提是 `MOVIE_DATA_DB` 指向
> `20261202` 那一版交付包，否则抽出来的不是同一批行。

抽样库校验（2026-12-10，已在本机复核一致）：

```text
sha256=4dcd2c245bab1fa2bfdf2ec40ce48a521dea364d7caa5d19d2f24a5d25c07f19
bytes=109494272
entity: 5000        entity_genre: 13825    entity_person: 53970
entity_product: 9628  genre_dim: 27        metadata: 9
person: 34817       person_alias: 36809    product: 10228
product_genre: 25612  review: 63740
```

> 不要提交 `sample.sqlite`；它已在 `.gitignore` 中按 `*.sqlite` 忽略。
> **不要各自重新抽样**：`make_sample.py` 的结果依赖源库内容，源库一变，同样的 seed 也会抽出不同的行。
> 统一用上面那份 `sample.sqlite`（sha256 对得上就是同一份）。

#### 全量 `movie_dw`（只用于展示）

从交付包装载，不在本项目脚本里。它比 `movie_dw_sample` 多出的是数据量，不是结构——
表结构完全一致，所以同一份 SQL 两边都能跑。但**不要拿它跑验收**：golden 是抽样口径。

#### 没有目标库数据时

- 单元测试用 `FakeQueryExecutor`（结果在代码里构造），不依赖数据库，也不读 `recorded/` 文件；
- 集成测试用 Testcontainers，自带空库，只验证 schema 与 SQL 语法；
- 比较引擎的单测直接用 `golden/` + 代码构造的 `QueryResult`，不需要真实引擎；
- 真实 golden 必须来自 ETL bench，不能用样例冒充。

## 3. 地址

| 服务 | 地址 | 凭据 |
|---|---|---|
| 前端 | <http://localhost:5173>（被占用时 Vite 自动 +1，本机是 **5174**） | - |
| 后端 API | <http://localhost:8080/api> | - |
| Swagger UI | <http://localhost:8080/swagger-ui.html> | - |
| 健康检查 | <http://localhost:8080/actuator/health> | - |
| Neo4j Browser | <http://localhost:7474> | `neo4j` / `datatrust123` |
| ActiveMQ 控制台 | <http://localhost:8161> | `admin` / `admin` |
| PostgreSQL | `localhost:5432` | `datatrust` / `datatrust` |
| Hive / Spark Thrift | `jdbc:hive2://localhost:10000` | 无认证（本地） |
| Spark UI | <http://localhost:4040> | 仅 `--profile hive` 时 |

### 3.1 接口自检（第一组已实现）

后端起来后，按顺序跑一遍，确认组装层是通的：

```bash
# 0) 契约包就绪检查：期望能看到 movie-dw，以及「查询实现 0/33」
curl -s "http://localhost:8080/api/packs" | jq .

# 1) 导入套件：期望 cases=17, implementations=33
curl -s -X POST "http://localhost:8080/api/suites/import" | jq .

# 2) 套件列表：期望 1 条
curl -s "http://localhost:8080/api/suites" | jq .

# 3) 触发运行：返回 202 + Location: /api/runs/{id}，由 JMS 编排器异步执行
curl -s -i -X POST "http://localhost:8080/api/runs" \
  -H "Content-Type: application/json" -d '{}'

# 4) 查运行：轮询直到 progress.state 变为 SUCCESS（或 FAILED/CANCELLED）
curl -s "http://localhost:8080/api/runs/1" | jq .

# 5) Gate 评估：按真实结果与问题台账判定 PASS / WARN / BLOCK
curl -s -X POST "http://localhost:8080/api/gates/evaluate" \
  -H "Content-Type: application/json" -d '{"runId":1}' | jq .

# 6) 错误模型：期望 404 + {code, message, details, traceId}
curl -s "http://localhost:8080/api/runs/999999" | jq .

# 7) 报告导出（A2）：默认 JSON；format=md 返回 Markdown；响应带 Content-Disposition 文件名
curl -s "http://localhost:8080/api/reports/1?format=json" | jq '.schemaVersion, .run.id, .gate.decision'
curl -s "http://localhost:8080/api/reports/1?format=md"

# 8) 报告负向：未知运行 404 NOT_FOUND；非法格式 400 INVALID_REQUEST
curl -s -o NUL -w "%{http_code}\n" "http://localhost:8080/api/reports/999999"
curl -s -o NUL -w "%{http_code}\n" "http://localhost:8080/api/reports/1?format=pdf"
```

> 三套引擎与抽样数据都就绪时，运行完成后 `GET /api/runs/{id}/results` 应为 33 条全部 `PASS`、证据 `LIVE`，
> `GET /api/runs/{id}/assertions` 为 24 条全部 `PASS`，Gate 为 `PASS`（2026-12-22 运行 #13 实测）。
> 若某个引擎未启动或数据未装载，对应实现会记为 `ERROR`/`FAIL`，Gate 阻断；不会伪造通过。
>
> Gate 评估会顺带同步问题台账：失败结果自动建单，通过后自动关闭，回归后自动重开。想验证这条链路，可以按 `docs/contracts.md` §9.5 的规则手工插入一条 `test_result` 再评估。
>
> 不想装 `jq` 就去 Swagger UI：<http://localhost:8080/swagger-ui.html>。

### 3.2 前端自检（第三组已实现）

```bash
cd frontend
npm install
npm run dev
```

打开 <http://localhost:5173>，预期：

- 首次打开若库里没有套件，会自动调用 `POST /api/suites/import`；侧边栏显示 `17 cases · 33 impls`。
- 概览页显示最近运行；没有运行时显示空态，不报错。
- 新建运行后跳到运行页；M3 编排器未接入时状态为 `FAIL`，Gate 为 `PENDING`。
- 证据页点“重新评估”后 Gate 变为 `BLOCK`，发现页出现自动建单的问题。
- 差异页在没有比较结果时显示空态，不伪造差异行。
- 运行抽屉底部与证据页右上角的「导出 JSON」/「导出 Markdown」导出当前选中运行的报告，浏览器下载 `datatrust-run-<id>.json/.md` 并提示「报告已导出：…」。
- 覆盖页按契约 → 实现 → 运行 → 发现 → Gate 展示证据链；没有运行时显示空态。

前端只读真实 API，映射集中在 `frontend/src/data/adapters.js`，数据加载在 `frontend/src/data/usePlatform.js`；页面不再引用 `mock.js`（该文件已删除）。

## 4. 环境变量

| 变量 | 默认值 | 说明 |
|---|---|---|
| `DATATRUST_DB_URL` | `jdbc:postgresql://localhost:5432/datatrust` | 元数据库 |
| `DATATRUST_DB_USER` | `datatrust` | 元数据库用户 |
| `DATATRUST_DB_PASSWORD` | `datatrust` | 元数据库密码 |
| `DATATRUST_BROKER_URL` | `vm://localhost?broker.persistent=false` | JMS |
| `DATATRUST_BROKER_IN_MEMORY` | `true` | 内嵌 broker |
| `DATATRUST_NEO4J_URI` | `bolt://localhost:7687` | 图目标库（`engines/neo4j.yaml` 的 `uri` 占位符默认值） |
| `DATATRUST_NEO4J_USER` | `neo4j` | 图库用户（`engines/neo4j.yaml` 的 `username` 占位符默认值） |
| `DATATRUST_NEO4J_PASSWORD` | `datatrust123` | 图库密码（`engines/neo4j.yaml` 的 `password` 占位符默认值，与 `NEO4J_AUTH` 一致） |
| `DATATRUST_EXECUTOR_TIMEOUT_MS` | `60000` | 查询超时默认值 |
| `DATATRUST_EXECUTOR_MAX_ROWS` | `10000` | 行数上限默认值 |
| `DATATRUST_PACKS_ROOT` | `../packs` | pack 根目录 |
| `DATATRUST_PYTHON` | `python` | 页面一键装载运行 `scripts/run_bootstrap.py` 的 Python |
| `DATATRUST_POWERSHELL` | `powershell` | `hive`/`neo4j` loader 与原生对话框的 PowerShell |
| `DATATRUST_DATA_DIR` | 空 | 页面一键装载默认「数据目录」（也可在页面输入或选择） |
| `DATATRUST_ETL_REPO` | 空 | 默认 ETL 仓库目录（页面只显示一个数据目录输入框，同时作为 `dataDir` 与 `etlRepo` 提交；接口仍可分别传；缺省回退 `DATATRUST_DATA_DIR`） |
| `POSTGRES_PASSWORD` | 未设置时回退 `datatrust.target.postgres-password`（默认 `datatrust`） | 目标库 PostgreSQL 密码（`engines/postgres.yaml` 的 `password` 占位符） |
| `NEO4J_PASSWORD` | `datatrust123` | 仅 compose 的 `NEO4J_AUTH` 使用；后端连 Neo4j 用 `DATATRUST_NEO4J_PASSWORD`（占位符默认值同），两端应保持一致 |
| `SERVER_PORT` | `8080` | 后端端口 |

## 5. 常用命令

```bash
# 编译（跳过测试）
mvn -f backend/pom.xml -DskipTests package

# 跑测试
mvn -f backend/pom.xml test

# 只起基础设施
docker compose -f docker/docker-compose.yml up -d postgres neo4j activemq

# 起全套
docker compose -f docker/docker-compose.yml --profile full up -d --build

# 看后端日志
docker compose -f docker/docker-compose.yml logs -f backend

# 重置数据库（会删数据）
docker compose -f docker/docker-compose.yml down -v

# 前端构建
cd frontend && npm run build
```

## 6. 排错

| 现象 | 原因 | 处理 |
|---|---|---|
| `Connection refused: 5432` | PG 未启动/端口冲突 | `docker compose ps`；改 `.env` 端口 |
| Flyway 校验失败 | 改了已执行迁移 | 本地 `down -v` 重建；不要改历史迁移 |
| `movie_dw` / `movie_dw_sample` 不存在 | initdb 只在首次执行，抽样库需脚本装载 | `powershell -ExecutionPolicy Bypass -File scripts/bootstrap_demo.ps1 -EtlRepo <ETL 仓库>` |
| 运行结果里某引擎 `ERROR`/`FAIL` | 对应容器未起或数据未装载 | `docker compose ps`；按 `docker/README.md` 重跑对应装载步骤 |
| ActiveMQ 连不上 | broker-url 错/容器未起 | 检查 `DATATRUST_BROKER_URL` |
| Neo4j 认证失败 | 密码不一致 | 看 `NEO4J_AUTH` / `NEO4J_PASSWORD` 与 `DATATRUST_NEO4J_PASSWORD`（`engines/neo4j.yaml` 占位符） |
| 点「选择目录」没有弹出对话框或等待超时 | 后端不在用户可交互的桌面上（如由后台服务/非交互终端启动） | 在登录后的本机终端里重启后端；或直接在输入框粘贴目录路径（`open-directory` 也会受同一限制） |
| 一键装载失败 | 容器未起、数据目录不对、库名守卫拒绝 | 看页面任务日志或 `run_bootstrap.py --dry-run`；先 `docker compose ps` 确认容器 healthy |
| 一键装载报 `未知步骤` / `未定义变量` | `bootstrap.yaml` 与请求不一致 | 收起后重新展开「装载数据」（或刷新页面）重新读取 `bootstrap.yaml`；`--var KEY=VALUE` 或 `DATATRUST_DATA_DIR` 提供变量 |
| Swagger 404 | 路径大小写 | 用 `/swagger-ui.html` |
| 测试卡住 | Testcontainers 拉镜像慢 | 先 `docker pull`；或跳过集成测试 |
| 端口 8080 占用 | 其他进程 | `SERVER_PORT=8081` |
| Hive 重跑 `load_sample.ps1` 报 `Permission denied` | 容器内 Parquet 属主是 root | 脚本已修复：`docker cp` 后 `chown spark:spark`；确保使用最新脚本 |

## 7. 演示前清单

- [ ] `docker compose ps` 中 postgres / neo4j / activemq 均为 healthy/running；需要 Hive 时 `--profile hive` 的 spark 也 healthy。
- [ ] 后端启动无异常，`/actuator/health` 为 `UP`。
- [ ] Swagger UI 可打开。
- [ ] 已导入套件与引擎配置。
- [ ] B01 在 PG、Neo4j、Spark 上跑通（或使用 `recorded/` 回放）。
- [ ] Hive 证据来源为 `LIVE` 或 `RECORDED`，报告中标注。
- [ ] 差异页、发现页、Gate 结论可展示。
- [ ] 断网时演示路径仍可走（`fixtures/recorded/`）。
- [ ] 备份一次成功运行的报告与截图。
