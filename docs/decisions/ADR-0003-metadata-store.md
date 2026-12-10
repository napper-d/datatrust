# ADR-0003：PostgreSQL 作为元数据存储

- 状态：Accepted
- 日期：2026-12-09
- 决策者：M1
- 相关：`application.yml`、`V1__baseline.sql`、`docker/docker-compose.yml`

## 背景

平台需要持久化引擎配置、数据集、套件、运行、结果、问题、血缘、Gate。
候选：H2（内存/文件）、SQLite、PostgreSQL。

## 选项

1. **H2**：零依赖，启动快；但与目标 PostgreSQL 方言不同，JSONB/窗口/类型行为有差异。
2. **SQLite**：单文件，简单；并发写弱，JSON 支持有限。
3. **PostgreSQL**：与目标库同方言，JSONB、索引、事务成熟；需要容器。

## 决策

选 **3**：元数据与查询目标都使用 PostgreSQL，但分库：

- `datatrust`：元数据（Flyway 管理）。
- `movie_dw`：查询目标（只读）。

本地由 Docker Compose 提供；测试用 Testcontainers。

## 理由

- 同一方言减少“开发通过、演示失败”。
- JSONB 适合存 diff、规则参数、运行摘要。
- 团队已经在 ETL 项目里熟悉 PostgreSQL。
- Testcontainers 让 CI 与本地一致。
- Docker 本来就是项目依赖（Neo4j、ActiveMQ），不额外增加门槛。

## 后果

**正面**

- 迁移脚本只有一套，行为可预测。
- 复杂查询（趋势、聚合）可直接用 SQL。
- 备份/重置简单（`pg_dump` / `down -v`）。

**负面 / 风险**

- 开发者必须启动 Docker 才能跑后端；首次拉镜像较慢。
- 无 Docker 时只能跑单元测试（集成测试自动跳过）。

**缓解**

- `docs/runbook.md` 写明启动顺序与排错。
- 集成测试 `disabledWithoutDocker = true`，不阻塞无 Docker 环境。
- 提供 `--profile full` 一键起后端。

## 未采纳

- H2：方言漂移风险大于便利性。
- SQLite：并发与 JSON 能力不足。
