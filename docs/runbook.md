# 运行手册

> Owner：M3 ｜ 更新：2026-12-11

## 1. 前置条件

| 工具 | 版本 | 检查 |
|---|---|---|
| JDK | 21 | `java -version` |
| Maven | 3.9+ | `mvn -v` |
| Node | 20+ | `node -v` |
| Docker | 24+ | `docker --version` |

## 2. 首次启动

```bash
# 1) 基础设施
docker compose -f docker/docker-compose.yml up -d postgres neo4j activemq

# 2) 等待健康
docker compose -f docker/docker-compose.yml ps

# 3) 后端（连容器 ActiveMQ；默认内嵌 broker 可省略这两行）
export DATATRUST_BROKER_URL=tcp://localhost:61616
export DATATRUST_BROKER_IN_MEMORY=false
mvn -f backend/pom.xml spring-boot:run

# 4) 前端（另开终端）
cd frontend
npm install
npm run dev
```

首次启动时 Flyway 会自动执行 `V1`–`V5` 五个迁移（基线 / 验收模型 / 4 态问题 / 证据来源 / 结果实际行）。

### 2.1 目标库数据

`movie_dw` 的数据**不在本仓库**。仓库只保留契约、golden 与回放数据。

#### 两个库，别搞混

| 库 | 内容 | 用途 | 谁建 |
|---|---|---|---|
| `movie_dw` | 全量（product 253,059 / review 1,916,021） | **只能展示** | 手工，见下 |
| `movie_dw_sample` | 抽样（product 10,228 / review 63,740） | **验收运行必须连它** | 手工，见下 |

19 份 golden 全部是 `20261202-sample`，从 `sample.sqlite` 生成。**golden 和被测数据必须同源**，
否则 B01 这类计数查询会全部误报不一致。

> `docker/initdb/01-databases.sql` 目前只 `CREATE DATABASE movie_dw`，
> **没有建 `movie_dw_sample`**。首次使用要手工建一次：
>
> ```bash
> docker exec datatrust-postgres psql -U datatrust -d datatrust -c "CREATE DATABASE movie_dw_sample;"
> ```

#### 数据源

| 数据 | 大小 | 位置 | 用途 |
|---|---|---|---|
| 交付包 `电影数据集.sqlite` | 2.29 GiB | 组员云盘（见 ETL 项目 `data/DOWNLOAD.md`） | 全量基线 |
| 抽样库 `sample.sqlite` | 104 MiB | ETL 项目 `data/sample.sqlite` | golden 与本地开发 |

抽样库校验（2026-12-10）：

```text
sha256=4dcd2c245bab1fa2bfdf2ec40ce48a521dea364d7caa5d19d2f24a5d25c07f19
bytes=109494272
entity: 5000        entity_genre: 13825    entity_person: 53970
entity_product: 9628  genre_dim: 27        metadata: 9
person: 34817       person_alias: 36809    product: 10228
product_genre: 25612  review: 63740
```

> 不要提交 `sample.sqlite`；它已在 `.gitignore` 中按 `*.sqlite` 忽略。
> 需要重建时用 ETL 项目的 `python scripts/make_sample.py`，不要手改抽样库。

#### 导入 PostgreSQL（M2 负责）

`movie_dw_sample` 现在**没有表和数据**。M2 的第一项任务是提供
`packs/movie-dw/queries/postgres/` 与一个可重复的导入脚本，
把 `sample.sqlite` 的 11 张表装载进 `movie_dw_sample`，并保证：

- 建表 DDL 以交付包内的 `建表参考.sql` 为准，**不要**从 SQLite 类型直接猜 PG 类型；
- 导入后行数与上表一致；
- 重复执行不产生重复数据（先 `TRUNCATE` 或幂等 upsert）；
- 导入脚本与查询实现分开，golden 不因导入方式改变。

> **注意**：`packs/movie-dw/engines/postgres.yaml` 现在写的是
> `jdbc:postgresql://localhost:5432/movie_dw`（全量库）。验收前要改成 `movie_dw_sample`，
> 否则 33 个实现会因数据范围不同全部误报。改哪个库属于配置决定，见 `docs/share.md` §4。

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

# 3) 触发运行：期望 202，返回体里 status=FAILED
curl -s -i -X POST "http://localhost:8080/api/runs" \
  -H "Content-Type: application/json" -d '{}'

# 4) 查运行：期望 progress.state=FAILED，counts 全 0
curl -s "http://localhost:8080/api/runs/1" | jq .

# 5) Gate 评估：期望 decision=BLOCK，reasons 含 CASE_NOT_EXECUTED
curl -s -X POST "http://localhost:8080/api/gates/evaluate" \
  -H "Content-Type: application/json" -d '{"runId":1}' | jq .

# 6) 错误模型：期望 404 + {code, message, details, traceId}
curl -s "http://localhost:8080/api/runs/999999" | jq .
```

> **`status=FAILED` 与 `decision=BLOCK` 都是预期行为**，不是 bug：M3 的 `RunOrchestrator` 还没交付，兜底编排器不会执行任何查询，并把原因写进 `test_run.summary`。没有结果就没有证据，Gate 必须阻断。M3 一接入真实实现，这个兜底会自动失效（`OrchestratorAutoConfiguration`）。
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
| `DATATRUST_NEO4J_URI` | `bolt://localhost:7687` | 图目标库 |
| `DATATRUST_NEO4J_USER` | `neo4j` | 图库用户 |
| `DATATRUST_NEO4J_PASSWORD` | `datatrust123` | 与 `NEO4J_AUTH` 一致 |
| `DATATRUST_EXECUTOR_TIMEOUT_MS` | `60000` | 查询超时 |
| `DATATRUST_EXECUTOR_MAX_ROWS` | `10000` | 行数上限 |
| `DATATRUST_PACKS_ROOT` | `../packs` | pack 根目录 |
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
| `movie_dw` 不存在 | initdb 只在首次执行 | 手动 `CREATE DATABASE movie_dw;` |
| ActiveMQ 连不上 | broker-url 错/容器未起 | 检查 `DATATRUST_BROKER_URL` |
| Neo4j 认证失败 | 密码不一致 | 看 `NEO4J_AUTH` 与 `NEO4J_PASSWORD` |
| Swagger 404 | 路径大小写 | 用 `/swagger-ui.html` |
| 测试卡住 | Testcontainers 拉镜像慢 | 先 `docker pull`；或跳过集成测试 |
| 端口 8080 占用 | 其他进程 | `SERVER_PORT=8081` |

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
