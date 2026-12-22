# Neo4j 引擎

M4 · 2026-12-17 · [查询目录](../packs/movie-dw/queries/neo4j/README.md) · [血缘分析](lineage.md)

## 运行配置

连接参数全部来自 `packs/movie-dw/engines/neo4j.yaml`（`EngineRegistry` 启动时写入 `engine_profile`），不再使用 Spring Boot 的全局 `spring.neo4j.*` 自动配置（`Neo4jAutoConfiguration` 已排除）：

```yaml
engine:
  name: neo4j
  type: NEO4J
  language: CYPHER
  uri: ${DATATRUST_NEO4J_URI:bolt://localhost:7687}
  username: ${DATATRUST_NEO4J_USER:neo4j}
  password: ${DATATRUST_NEO4J_PASSWORD:datatrust123}
  readOnly: true
  timeoutMs: 120000
  maxRows: 10000
```

`${ENV:default}` 占位符在建立连接时由 `EnvPlaceholders` 解析：环境变量优先，未设置时用冒号后的默认值（与 compose 的 `NEO4J_AUTH=neo4j/datatrust123` 一致）。`Neo4jConnections` 按引擎名懒创建 Driver，密码不落库（只存占位符原文）。容器 Compose 的密码变量是 `NEO4J_PASSWORD`，两端应保持一致。空容器不含电影数据。

> 2026-12-22 更新：现场不再手工 `docker run` 独立 Neo4j。`docker compose -f docker/docker-compose.yml up -d neo4j` 启动的 `datatrust-neo4j`（卷 `datatrust_neo4jdata`）由 `packs/movie-dw/bootstrap.yaml` 的 `neo4j` 步骤（通用 `scripts/loaders/neo4j_load.ps1`，`docker/neo4j/load_sample.ps1` 为兼容薄封装）导入抽样图 CSV（与 `Neo4jSampleIT` 同一组 9 个文件；94,790 节点 / 141,163 关系），`scripts/bootstrap_demo.ps1` 已包含该步骤。真实运行 #13 的 12 条 Neo4j 查询全部 `LIVE` / `PASS`。

`Neo4jQueryExecutor` 由 CaseRunner 按 `engineType()`（`NEO4J`）自动发现。参数直接沿用套件中的 snake_case，按用例为省略的可选条件补 null。Driver 使用 READ 会话和显式事务，先 EXPLAIN 检查 READ_ONLY，再执行并回滚。只使用项目受信任的契约查询，连接线上库时应配置只读账号。超时使用事务级 timeoutMs，行数使用 maxRows，超出时返回前 N 行并设置 truncated。请求值为零时使用平台默认值。连接和认证错误分别标记 NEO4J_CONNECTION、NEO4J_AUTH。

`GraphNormalizer` 保留标量、空值和列表顺序。映射按键排序。节点记录标签和属性，关系记录类型和属性，路径按顺序记录节点、关系和遍历方向。内部 ID 不写入输出。S01 由 Cypher 排序后序列化为紧凑 JSON。结构自省读取节点标签、关系类型、属性类型与可空性，未推断主键。

## 数据模型与查询

测试依照上游 [图导出模型](https://github.com/napper-d/amazon-movie-warehouse/blob/114759e/warehouse/graph/load/export.py) 导入 Entity、Product、Person、Genre、Reviewer 和相应关系。只需基础边 BELONGS_TO、HAS_GENRE、DIRECTED、ACTED_IN、REVIEWED。B09、B10 现场遍历人物合作关系，S02 先算单部电影的评论量再汇总演员对，不依赖预计算边或 APOC。

Neo4j 5.26 可直接执行。测试导入不建额外索引或约束。已有上游库的 Entity.entity_id、Person.person_id 和 Genre.genre_id 唯一约束可用于定位节点。执行器不修改上游结构。

## 验证

常规 CI 通过 Testcontainers 启动独立 Neo4j，以最小数据运行 12 条查询，检查字段、只读、参数、截断、图结构和序列化。需要 JDK 21、Maven 和 Docker。

```powershell
mvn -f backend/pom.xml "-Dtest=Neo4j*Test,GraphNormalizerTest" test
```

带数据的测试单独运行。先从 ETL 的抽样库导出 CSV。下面的 PowerShell 示例在 DataTrust 根目录执行，使用 Python 3，ETL 文件只读。替换第一行的路径即可。

```powershell
$env:ETL_REPO = (Resolve-Path '../amazon-movie-warehouse').Path
Get-FileHash "$env:ETL_REPO/data/sample.sqlite" -Algorithm SHA256
@'
import os, sqlite3, sys
from pathlib import Path
repo = Path(os.environ["ETL_REPO"]).resolve()
sys.path.insert(0, str(repo))
from warehouse.graph.load.export import export
out = Path("tmp/graphcsv")
out.mkdir(parents=True, exist_ok=True)
with sqlite3.connect((repo / "data/sample.sqlite").as_uri() + "?mode=ro", uri=True) as db:
    export(db, out)
'@ | py -3 -B -
if ($LASTEXITCODE) { throw 'CSV export failed' }
$env:DATATRUST_NEO4J_CSV = (Resolve-Path tmp/graphcsv).Path
mvn -f backend/pom.xml "-Dtest=Neo4jSampleIT" test
```

Neo4jSampleIT 将九个需要的 CSV 复制到独立容器，通过 neo4j-admin 导入临时图。测试由 Spring 启动执行器，调用 SuiteImportService 将真实套件写入临时 PostgreSQL，再用 CasePlanner 从快照、引擎配置和查询文件组装请求。检查列名、行数、顺序、截断标记，并用平台 ValueEquality 逐格比较。退出后 Testcontainers 回收临时库。本地 CSV 位于 Git 忽略的 tmp/ 下，禁止提交原始数据。

### 2026-12-17 本地验证

| 范围 | 结果 |
|---|---|
| B01、B02、B05–B11、S01–S03 | 12 条通过，271 行，943 个单元格 |
| 测试图 | 94,790 个节点，141,163 条关系 |
| 文件 | 109,416,448 字节，SHA-256 为 `d174e15f5e1ef1aad33f44ab2a10ec1af377e592dad9f9d4a72b8eb68a0053c5` |

本地抽样库的 11 张表行数与[运行手册](runbook.md)相符，文件哈希不同。另将每份 golden 的 params 传给上游 114759e 的 `bench/catalog/reference/*.sql`，在只读 SQLite 上独立核对了 12 条查询的列名、行序和全部值，均与 golden 一致。该结论仅覆盖这 12 条查询，正式统一验收仍需核实团队指定的抽样文件。
