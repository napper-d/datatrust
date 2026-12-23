# Neo4j 引擎

M4 · [查询目录](../packs/movie-dw/queries/neo4j/README.md) · [血缘分析](lineage.md)

## 运行配置

套件的 [neo4j.yaml](../packs/movie-dw/engines/neo4j.yaml) 声明引擎名 `neo4j`、类型 `NEO4J`、语言 `CYPHER` 和数据集 `movie_dw`。`EngineRegistry` 在启动时将配置写入 `engine_profile`。`Neo4jConnections` 首次使用时按引擎名创建并缓存 Driver，关闭应用时统一释放。

| 配置 | 来源与作用 |
|---|---|
| 连接 | `DATATRUST_NEO4J_URI`、`DATATRUST_NEO4J_USER`、`DATATRUST_NEO4J_PASSWORD` 由 `EnvPlaceholders` 在建立连接时解析。使用 Compose 时使后端密码与容器的 `NEO4J_PASSWORD` 一致。 |
| 执行限制 | `CasePlanner` 先读套件默认值，再使用引擎配置覆盖。当前引擎声明 `readOnly: true`、`timeoutMs: 120000`、`maxRows: 10000`。 |

> 2026-12-22 更新：现场不再手工 `docker run` 独立 Neo4j。`docker compose -f docker/docker-compose.yml up -d neo4j` 启动的 `datatrust-neo4j`（卷 `datatrust_neo4jdata`）由 `packs/movie-dw/bootstrap.yaml` 的 `neo4j` 步骤（通用 `scripts/loaders/neo4j_load.ps1`，`docker/neo4j/load_sample.ps1` 为兼容薄封装）导入抽样图 CSV（与 `Neo4jSampleIT` 同一组 9 个文件；94,790 节点 / 141,163 关系），`scripts/bootstrap_demo.ps1` 已包含该步骤。真实运行 #13 的 12 条 Neo4j 查询全部 `LIVE` / `PASS`。

## 从契约到验收结果

1. `CasePlanner` 从套件快照、引擎配置和查询文件组装请求。`CaseRunner` 按 `engineType()` 选择 `Neo4jQueryExecutor`。`QueryParameters.cypher` 扫描正文中的 `$name`，为套件省略的参数补 `null`，跳过字符串和注释。
2. 执行器打开 READ 会话和显式事务，先用 `EXPLAIN` 检查计划类型为 `READ_ONLY`。`explain()` 只做预检，随后回滚。正式验收调用 `execute()`，检查通过后读取结果并回滚。连接线上库时应配置只读账号。
3. 事务按 `timeoutMs` 超时。超过 `maxRows` 时只保留前 N 行，`truncated=true`。恰好 N 行时不标截断。请求未提供正数限制时执行器采用平台默认值。连接与认证异常分别标为 `NEO4J_CONNECTION` 和 `NEO4J_AUTH`。
4. `CaseRunner` 将结果按契约列对齐，交给比较器与已有 Golden 比较。引擎间对照用于诊断，执行器不生成或改写 Golden。查测试证据血缘时使用平台 PostgreSQL，执行这些 Cypher 时才需要目标 Neo4j 在线。

`GraphNormalizer` 保留标量、空值和列表顺序。映射按键排序。节点记录标签和属性，关系记录类型和属性，路径按顺序记录节点、关系和遍历方向。内部 ID 不写入输出。S01 的类型、导演和演员列表先由 Cypher 排序，再由 `GraphNormalizer` 序列化为紧凑 JSON。结构自省读取节点标签、关系类型、属性类型与可空性，未推断主键。

## 数据模型与查询

测试依照上游 [图导出模型](https://github.com/napper-d/amazon-movie-warehouse/blob/114759e/warehouse/graph/load/export.py) 导入 Entity、Product、Person、Genre、Reviewer 和相应关系。只需基础边 BELONGS_TO、HAS_GENRE、DIRECTED、ACTED_IN、REVIEWED。B09、B10 现场遍历人物合作关系，S02 先算单部作品的评论量再汇总演员对，不依赖预计算边或 APOC。

Neo4j 5.26 可直接执行。测试导入不建额外索引或约束。已有上游库的 Entity.entity_id、Person.person_id 和 Genre.genre_id 唯一约束可用于定位节点。执行器不修改上游结构。

## 验证

在仓库根目录使用 JDK 21、Maven 和 Docker 运行以下定向测试。Testcontainers 启动独立的 PostgreSQL 和 Neo4j。血缘测试检查覆盖与历史证据，Neo4j 测试用最小数据运行 12 条查询，检查列名、只读、参数、截断和图结构序列化。

```powershell
mvn -B -f backend/pom.xml "-Dtest=Lineage*Test,Neo4j*Test,GraphNormalizerTest" test
```

[Neo4jSampleIT](../backend/src/test/java/com/example/datatrust/executor/neo4j/Neo4jSampleIT.java) 单独读取抽样数据。未设置 `DATATRUST_NEO4J_CSV` 时该测试会跳过。已有导出目录可直接将该变量设为目录的绝对路径，再执行下方最后一条命令。需要重新导出时，先从 ETL 的抽样库生成 CSV。下面的 PowerShell 示例在 DataTrust 根目录执行，使用 Python 3，ETL 文件只读。替换第一行的路径即可。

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
mvn -B -f backend/pom.xml "-Dtest=Neo4jSampleIT" test
```

测试需要 `Entity`、`Product`、`Genre`、`Person`、`Reviewer`、`BELONGS_TO`、`HAS_GENRE`、`REVIEWED` 和 `credits` 九份 `.csv`。`Neo4jSampleIT` 将文件复制到独立容器，通过 neo4j-admin 导入临时图。测试由 Spring 启动执行器，调用 SuiteImportService 将真实套件写入临时 PostgreSQL，再用 CasePlanner 从快照、引擎配置和查询文件组装请求。检查列名、行数、顺序、截断标记，并用平台 ValueEquality 逐格比较。退出后 Testcontainers 回收临时库。本地 CSV 位于 Git 忽略的 tmp/ 下，禁止提交原始数据。

### 2026-12-17 本地验证

| 范围 | 结果 |
|---|---|
| B01、B02、B05–B11、S01–S03 | 12 条通过，271 行，943 个单元格 |
| 测试图 | 94,790 个节点，141,163 条关系 |
| 文件 | 109,416,448 字节，SHA-256 为 `d174e15f5e1ef1aad33f44ab2a10ec1af377e592dad9f9d4a72b8eb68a0053c5` |

本地抽样库的 11 张表行数与[运行手册](runbook.md)相符，文件哈希不同。另将每份 golden 的 params 传给上游 114759e 的 `bench/catalog/reference/*.sql`，在只读 SQLite 上独立核对了 12 条查询的列名、行序和全部值，均与 golden 一致。该结论仅覆盖这 12 条查询，正式统一验收仍需核实团队指定的抽样文件。
