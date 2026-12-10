# docker — 本地基础设施

> Owner：**M3**

## 服务

| 服务 | 镜像 | 端口 | 用途 |
|---|---|---|---|
| `postgres` | `postgres:16-alpine` | 5432 | 元数据库 `datatrust` + 目标库 `movie_dw` |
| `neo4j` | `neo4j:5.26-community` | 7474 / 7687 | 图目标库 |
| `activemq` | `apache/activemq-classic:6.1.4` | 61616 / 8161 | JMS |
| `spark` | `apache/spark:3.5.1` | 10000 / 4040 | 目标数仓（Hive 方言），`--profile hive`，默认不启动 |
| `backend` | 本地构建 | 8080 | 可选，`--profile full` |

## 常用命令

```bash
# 只起基础设施（开发默认）
docker compose -f docker/docker-compose.yml up -d postgres neo4j activemq

# 查看状态
docker compose -f docker/docker-compose.yml ps

# 看日志
docker compose -f docker/docker-compose.yml logs -f postgres

# 连元数据库
docker exec -it datatrust-postgres psql -U datatrust -d datatrust

# 连 movie_dw
docker exec -it datatrust-postgres psql -U datatrust -d movie_dw

# 起全套（含 backend）
docker compose -f docker/docker-compose.yml --profile full up -d --build

# 起 Hive 目标数仓（单机 Spark，HiveServer2 监听 10000）
docker compose -f docker/docker-compose.yml --profile hive up -d spark
docker exec -it datatrust-spark /opt/spark/bin/beeline -u jdbc:hive2://localhost:10000 -e "SELECT 1"

# 停止
docker compose -f docker/docker-compose.yml down

# 停止并清空数据（谨慎）
docker compose -f docker/docker-compose.yml down -v
```

## 初始化

- `initdb/01-databases.sql` 只在 **首次创建卷** 时执行。
- 如果 `movie_dw` 不存在：`docker compose down -v` 后重来，或手动 `CREATE DATABASE movie_dw;`。
- 元数据表由 Flyway 在 backend 启动时创建。

## 端口冲突

复制 `.env.example` 为 `.env`，修改：

```bash
POSTGRES_PORT=55432
NEO4J_HTTP_PORT=7475
ACTIVEMQ_OPENWIRE_PORT=61617
```

后端用环境变量覆盖：

```bash
DATATRUST_DB_URL=jdbc:postgresql://localhost:55432/datatrust \
DATATRUST_BROKER_URL=tcp://localhost:61617 \
DATATRUST_NEO4J_URI=bolt://localhost:7687 \
DATATRUST_NEO4J_PASSWORD=datatrust123 \
mvn -f backend/pom.xml spring-boot:run
```

## 说明

- 现场演示可承诺 PostgreSQL + Neo4j + 单机 Spark（`--profile hive`）；Hive 查询也可用 `fixtures/recorded/` 回放。
- Spark 只跑 `local[4]` + 2g driver，用于验证查询语义，不做集群/性能叙事；容器内 `warehouse` 是临时的，重启后由 M3 的装载脚本重建。
- ActiveMQ 控制台：<http://localhost:8161>（`admin` / `admin`）。
- 数据卷命名：`datatrust_pgdata`、`datatrust_neo4jdata`、`datatrust_activemqdata`。
