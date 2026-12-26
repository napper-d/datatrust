# 扩展指南：新引擎、新 pack

> Owner：M1 ｜ 更新：2026-12-22 ｜ 对应分支 `feat/extensible-p0`
> 相关：[contracts.md](contracts.md)（字段 schema）、[`packs/_template/`](../packs/_template/README.md)（可复制模板）、[runbook.md](runbook.md)（环境）

P0 之后，平台不再写死引擎类型、pack 名字、表名或装载脚本。扩展前先选路径：

| 你想加什么 | 要写什么 | 改 Java 吗 |
|---|---|---|
| 一个能用 JDBC 连的数据库（MySQL、DuckDB、SQL Server……） | 一份 `engines/<name>.yaml` + 查询文件 + 装载脚本（可选） | **不用** |
| 非 JDBC 的数据源（图库、HTTP API、自研协议） | 一个 `QueryExecutor` 实现类 + `engines/<name>.yaml` + 查询文件 | 写一个类 |
| 一份新的数据集 / 查询契约 | 复制 `packs/_template/`，按第 3 节填 | 不用 |

---

## 1. 新 JDBC 引擎（零 Java 代码）

以新增引擎 `mysql` 为例（换成任何 JDBC 数据库同理）。

### 1.1 声明引擎

在 pack 下新建 `packs/<pack-id>/engines/mysql.yaml`（文件名必须与 `name` 一致，全小写）：

```yaml
engine:
  name: mysql
  type: JDBC                    # 路由到通用 JdbcQueryExecutor；任意 JDBC 库都用 JDBC
  language: SQL                 # SQL；Hive 用 HIVE 类型，图库用 NEO4J 或自定义类型
  dialect: mysql                # 说明性字段，不参与路由
  dataset: movie_dw_sample
  url: jdbc:mysql://localhost:3306/movie_dw_sample
  username: datatrust
  password: ${MYSQL_PASSWORD:datatrust}   # 只允许 ${ENV} 或 ${ENV:default} 占位符
  readOnly: true                # 必须为 true，否则注册被拒绝
  timeoutMs: 60000
  maxRows: 10000
  owner: M1
```

- 启动时 `EngineRegistry` 会扫描所有 `packs/*/engines/*.yaml`（忽略 `_` 开头的目录）并 upsert 到
  `engine_profile`；`GET /api/engines` 可核对。重复启动只更新，不新增行。
- 校验只要求 `name`、`type`、`language`、`readOnly: true`、`url` 或 `uri` 之一；类型不再有白名单。
- 数据库只保存占位符原文（`passwordRef`），真实密码由 `EnvPlaceholders` 在建立连接时从环境变量解析。
- 驱动 jar 不在 classpath 时，在 `backend/pom.xml` 增加对应 JDBC 驱动依赖（这是唯一可能需要改的构建文件）。
- `timeoutMs` / `maxRows` 缺省时用 `datatrust.executor.*` 的全局默认值；`QueryRequest` 里的非零值优先。

### 1.2 写查询文件

在 `queries/mysql/` 下放 `<CASE>.sql`，与 `suite.yaml` 的 `implementations[].file` 对应：

```sql
-- 命名参数 :name；字符串、注释、:: 类型转换里的冒号不会被误认
SELECT p.asin, COUNT(*) AS review_count
FROM product p
JOIN review r ON r.asin = p.asin
WHERE r.review_date >= :date_from
  AND (:genre_id IS NULL OR p.genre_id = :genre_id)   -- 可选参数：调用方缺省时自动补 NULL
GROUP BY p.asin
ORDER BY review_count DESC, p.asin
```

通用 JDBC 执行器（`executor/jdbc/JdbcQueryExecutor`）的约束：

- 只接受**单条** `SELECT` / `WITH`（允许前导注释与末尾分号）；多条语句或 DML/DDL 直接报错。
- 参数用 `:name`（`QueryParameters.sql` 解析，跳过引号、`--`、`/* */`、`$$`/`$tag$` 与 `::`）；
  缺失参数统一补 `null`，不会报“参数未绑定”。
- `maxRows` 超出时截断并置 `truncated=true`（多取一行判断是否真的截断）。
- 超时：PostgreSQL 连接使用事务级 `SET TRANSACTION READ ONLY` + `SET LOCAL statement_timeout`；
  其它数据库依赖 Hikari 的 `readOnly=true` 与驱动能力，执行器仍只发只读 SQL。
- 连接/认证失败与 SQL 错误分别包装成 `QueryExecutionException`（`errorCode` 区分）。
- 结构自省 `JdbcSchemaIntrospector` 目前查的是 PostgreSQL 元数据；非 PG 数据库若要结构自省，
  需自行实现 `SchemaIntrospector`（不影响查询执行与验收）。

### 1.3 接入套件与血缘

在 `suite.yaml` 里给相关用例加实现，并声明 `tables`：

```yaml
    - queryId: B01
      params: { year_from: 1900, year_to: 2030 }
      tables: [product, review, entity]      # 血缘用的逻辑表名；可多张，自动去重
      output: [year, entity_count]
      key: [year]
      golden: golden/B01.json
      implementations:
        - { engine: postgres, language: SQL, file: queries/postgres/B01.sql }
        - { engine: mysql, file: queries/mysql/B01.sql }   # language 可省略，沿用 engines/mysql.yaml
```

- `engine` 只校验 `^[a-z0-9][a-z0-9_-]*$`，不再有固定枚举；`language` 可省略，写了就必须与引擎配置一致。
- 覆盖矩阵的引擎列由套件 `implementations` 动态生成，`TABLE` 节点由各用例 `tables` 动态生成，
  血缘里没有写死的 `MovieTables`。
- 问题台账、Gate、差异视图都按字符串引擎名工作，不需要登记白名单。
- `rules.yaml` 的每条规则可选 `engine`（默认 `postgres`），必须是 `engines/` 里声明过的 **JDBC** 引擎
  （断言走 `JdbcConnections`）；不写就是规范库。

### 1.4 装载数据（可选）

`bootstrap.yaml` 支持三种内置 loader（`pg` / `hive` / `neo4j`，选项白名单见 `scripts/run_bootstrap.py`）
和一个逃生口 `loader: script`。新 JDBC 库通常写一个脚本放进 pack：

```yaml
bootstrap:
  id: my-pack
  description: 装载 MySQL 验收库
  steps:
    - id: mysql
      loader: script
      description: 用 mysql 客户端导入 schema 与数据
      script: bootstrap/load_mysql.ps1
      options:
        database: movie_dw_sample
        dump: bootstrap/seed.sql
```

`loader: script` 会把下列环境变量传给脚本：`DATA_DIR`、`ETL_REPO`、`REPO_ROOT`、`PACK_DIR`、
`BOOTSTRAP_STEP_ID`、`BOOTSTRAP_PACK_DIR`，以及每个 option 的 `BOOTSTRAP_<KEY>`（如
`BOOTSTRAP_DATABASE`、`BOOTSTRAP_DUMP`）。`.py` 用 Python 执行，其余用 PowerShell 执行；
脚本位于 pack 内（路径相对 pack 目录解析），退出码非零即该步失败。
`${DATA_DIR}` / `${ETL_REPO}` 来自 `--data-dir` / `--etl-repo` 或环境变量
`DATATRUST_DATA_DIR` / `DATATRUST_ETL_REPO`，页面「装载数据」里输入的两个目录就是这两个变量。

### 1.5 验证

```powershell
python -X utf8 -B scripts/check_pack.py <pack-id>      # 结构、引用、密码占位符、bootstrap 步骤
mvn -B -f backend/pom.xml test                         # 不需要为 JDBC 引擎加测试也能过
# 重启后端后：
curl http://localhost:8080/api/engines                 # 应出现 mysql
curl -X POST "http://localhost:8080/api/suites/import?packId=<pack-id>"
```

页面：「数据集与契约」→「重新扫描」→「导入」→「装载数据」。

---

## 2. 新非 JDBC 引擎（写一个 SPI 实现类）

### 2.1 实现 `QueryExecutor`

在 `backend/src/main/java/com/example/datatrust/executor/<name>/` 下新建类并声明为 Spring Bean：

```java
package com.example.datatrust.executor.foo;

import com.example.datatrust.executor.spi.*;
import org.springframework.stereotype.Component;

@Component
public final class FooQueryExecutor implements QueryExecutor {

    @Override
    public String engineType() {
        return "FOO";              // 大写；与 engines/foo.yaml 的 type 对应
    }

    @Override
    public QueryResult execute(QueryRequest request) {
        // request.caseId() / engine() / language() / body() / parameters() / timeoutMs() / maxRows()
        // 1. 只读；2. 超时取消；3. 超 maxRows 截断并置 truncated=true
        // 4. 保持列顺序与行顺序；不做 NULL / 浮点归一化
        // 5. 失败统一 throw new QueryExecutionException(caseId, engine, message, cause)
        // 6. 连真实库返回的 QueryResult 用默认 evidenceSource=LIVE；回放 fixture 用 RECORDED
        throw new UnsupportedOperationException("TODO");
    }
}
```

`CaseRunner` 启动时收集所有 `QueryExecutor` Bean，按 `engineType()`（大写）建路由表，再用
`engine_profile.type` 查表；找不到执行器时该实现落一条 `ERROR` 结果，不会伪造 PASS。
所以新增类型**不需要改 `CaseRunner`、`CasePlanner` 或 `EngineRegistry` 的校验**。
两个 Bean 返回同一个 `engineType()` 时启动日志会告警，先注册的生效。

约束与可复用件：

- 超时/行数默认值注入 `ExecutorProperties`；占位符解析用 `config/EnvPlaceholders`。
- 环境变量占位符、只读要求、错误包装、`evidenceSource` 语义与 JDBC 引擎一致（见 `docs/contracts.md` §2）。
- 需要复用 JDBC 连接池语义的（例如某种 PG 兼容协议）优先考虑直接 `type: JDBC`，不要重复造轮子。

### 2.2 配置字段

`engines/<name>.yaml` 的 `type` 写你的类型（如 `FOO`），`language` 写查询语言（自由字符串，平台按大写透传），
`uri` 或 `url` 至少一个，`readOnly: true`，密码用 `${ENV:default}` 占位符。`EngineRegistry` 会把这些字段
存进 `engine_profile.config` JSON：

| YAML 字段 | config key | 说明 |
|---|---|---|
| `url` / `uri` | `url` / `uri` | 连接地址 |
| `username` | `username` | 用户名 |
| `password` | `passwordRef` | 只存占位符原文 |
| `dataset` / `dialect` / `owner` / `demoMode` | 同名 | 透传 |
| `timeoutMs` / `maxRows` | 同名 | 可选，缺省用全局默认 |
| `readOnly` | `readOnly` | 固定 `true` |

`RawEngine` 只认上表字段（未知字段被忽略）。如果新引擎需要额外的自定义配置项，在
`EngineRegistry.RawEngine` 增加字段并在 `config()` 里写入即可（一处小改动）；否则复用 `url`/`uri`/
`username`/`password`/`dialect`/`dataset` 这些已有槽位。

### 2.3 结构自省（可选）

`executor/spi/SchemaIntrospector` 是各引擎结构自省的约定接口（`String engineType()` +
`List<TableSchema> introspect()`）。目前没有自动注册或 REST 调用方，测试/后续能力按需直接实例化。
现有实现：`JdbcSchemaIntrospector`（PostgreSQL 元数据）、`HiveSchemaIntrospector`、`Neo4jSchemaIntrospector`。

### 2.4 查询文件、套件、血缘、规则、装载

与第 1 节完全相同：`queries/<name>/` 放查询正文；`suite.yaml` 的 `implementations[].engine` 写 `<name>`；
`tables` 写血缘逻辑表；`rules.yaml` 的 `engine` 只支持 JDBC 引擎；装载用 `pg`/`hive`/`neo4j` 或 `script`。

### 2.5 测试

- 单元测试：直接 `new FooQueryExecutor(...)` 测字段、顺序、截断、超时、异常包装与 `evidenceSource`。
- 若依赖真实服务：用 Testcontainers 写 `*IT`（`mvn test` 默认不跑 `*IT`）。
- 加一条 `EngineRegistryTest` 风格的断言：`type: FOO` 的 `engines/foo.yaml` 能注册成功（现有
  `acceptsNewEngineTypeWithoutCodeChanges` 已覆盖“任意类型不拒绝”）。

---

## 3. 新 pack

### 3.1 从模板复制

```powershell
# 在仓库根目录
Copy-Item -Recurse packs/_template packs/my-pack
```

`packs/_template/` 是一个**最小可校验**的模板（下划线前缀被后端与 `check_pack.py` 默认忽略）。
逐项修改（更细的字段表见 `packs/_template/README.md`）：

| 文件 | 要改什么 |
|---|---|
| `suite.yaml` | `suite.id`（与目录名一致）、`dataset`、`version`、用例列表；每条用例写 `params`、`tables`、`output`、`key`、`golden`、`implementations` |
| `engines/<name>.yaml` | 每个引擎一份；文件名 = `name`；`type: JDBC` 或你的 SPI 类型；密码只写 `${ENV:default}` |
| `queries/<engine>/*` | 各引擎查询正文（SQL `:name` / Cypher `$name`；可选参数缺失自动补 NULL） |
| `golden/<CASE>.json` | 标准答案，用 `make_golden.py` 从可信来源生成（见 3.2） |
| `rules.yaml` | 数据断言（`UNIQUENESS` / `FOREIGN_KEY` / `NULL_RATE` / `VALUE_RANGE`）；可选 `engine`（默认 `postgres`）；缺失则该 pack 没有断言 |
| `gate.yaml` | Gate 策略（默认 100% 验收口径）；运行时由 `GatePolicyLoader` 读取；缺失用后端默认策略，内容非法报错 |
| `bootstrap.yaml` | 一键装载步骤（`pg` / `hive` / `neo4j` / `script`）；缺失时页面提示手工装载 |
| `bootstrap/*` | 建表 SQL、派生表 SQL、DDL、自定义脚本 |

### 3.2 用 `make_golden.py` 生成 golden

`make_golden.py` **只做格式编码、校验与来源登记，不执行 SQL、不判定答案对错**。golden 必须来自
可信来源（规格文档、独立 oracle、ETL bench 的 golden 等），不能把被测引擎自己的输出当答案：

```powershell
# rows.json: [{"id": 1, "name": "a"}, ...]；rows.csv: 带表头、按 --columns 取列
python scripts/make_golden.py `
  --case-id Q01 --columns id,name `
  --rows rows.json --out packs/my-pack/golden/Q01.json `
  --source manual-spec --source-db docs/spec.md `
  --version 20261222-sample --params '{"limit": 10}'
```

- `--out` 可以是 `.json` 文件或 golden 目录（自动命名为 `<CASE>.json`）。
- 生成后在 `<golden_dir>/SOURCES.md` 追加/更新来源登记（按 `caseId` + `variant` 幂等）。
- `--source` 以 `candidate:` 开头会被拒绝（防止把候选实现输出当 golden）；`--variant` 用于多变体
  （如 `B14` 的 `series`，对应 `suite.yaml` 的 `goldenVariants`）。
- 列宽不一致、重复列、缺列、行类型不合法都会直接报错；`--params` 必须与 `suite.yaml` 的 `params` 一致。
- 已有 ETL bench golden 仍可用 `scripts/import_golden.py` 转换；新数据包推荐直接用 `make_golden.py`。

### 3.3 写 `bootstrap.yaml`

```yaml
bootstrap:
  id: my-pack                      # 建议与 suite.id 一致（check_pack 会核对）
  description: 重建 my-pack 的验收数据
  variables:                       # 自定义变量，可引用内置变量与 ${ENV:default}
    sampleSqlite: ${DATA_DIR}/data/sample.sqlite
    parquetDir: ${REPO_ROOT}/tmp/my-pack/movie_dw.db
  steps:
    - id: postgres                 # 步骤 id 唯一；页面可单独勾选
      loader: pg                   # pg | hive | neo4j | script
      description: 重建 my_pack_sample
      options:
        database: my_pack_sample
        container: datatrust-postgres
        user: datatrust
        sqlite: ${sampleSqlite}
        schema: bootstrap/schema.sql     # 相对 pack 目录
        derived: bootstrap/derived.sql   # 相对 pack 目录
        guardSuffix: _sample             # 库名守卫：拒绝重建不以该后缀结尾的库
        tables: [demo, demo_item]        # 按此顺序装载并核对行数
    - id: custom
      loader: script
      description: 自定义步骤
      script: bootstrap/custom.ps1
      options: { database: my_pack_sample }
```

内置变量：`${REPO_ROOT}`、`${PACK_DIR}`、`${DATA_DIR}`、`${ETL_REPO}`；`${ENV:default}` 读环境变量。
路径约定：`schema` / `derived` / `ddl` 相对 pack 目录；`sqlite` / `parquetDir` / `csvDir` /
`exportScript` / `exportPython` 相对仓库根（或写绝对路径）；`script` 相对 pack 目录。
每个 loader 允许的 options 是白名单（写错会报错并列出可用键）：

| loader | 脚本 | options |
|---|---|---|
| `pg` | `scripts/loaders/pg_load.py` | `database` `container` `user` `sqlite` `schema` `derived` `tables` `guardSuffix` |
| `hive` | `scripts/loaders/hive_load.ps1` | `database` `container` `jdbcUrl` `ddl` `containerRoot` `tables` `parquetDir` `sqlite` `exportScript` `exportPython` |
| `neo4j` | `scripts/loaders/neo4j_load.ps1` | `csvDir` `container` `volume` `image` `password` `nodes` `rels` `idType` |
| `script` | pack 内 `.ps1` / `.py` | 无白名单；每个键变成环境变量 `BOOTSTRAP_<KEY>` |

注意：`bootstrap.yaml` 的 `password` 必须写 `${ENV:default}` 占位符（`check_pack.py` 会检查）。
`run_bootstrap.py` 不启动容器：需要容器时先 `docker compose ... up -d`（`scripts/bootstrap_demo.ps1`
已经封装了「起容器 → 调用 `bootstrap_pack.ps1`」）。

### 3.4 校验与运行

```powershell
python -X utf8 -B scripts/check_pack.py my-pack       # 结构、引用、密码占位符、步骤
python -X utf8 -B scripts/run_bootstrap.py --pack my-pack --dry-run   # 只看将执行的命令
powershell -ExecutionPolicy Bypass -File scripts/bootstrap_pack.ps1 -Pack my-pack -DataDir <数据目录>
```

`check_pack.py` 的判定：

- **ERROR**（退出码非零）：suite/golden/engine/rules/gate/bootstrap 结构问题、golden 缺失或格式错误、
  实现引擎未在 `engines/` 声明、`tables` 非法或重复、规则 `engine` 未声明、`bootstrap` 步骤 id 重复 /
  loader 未知 / `script` 文件不存在 / `password` 不是占位符。
- **WARN**（不阻断）：查询文件尚未提供（运行时该实现记 `ERROR`）、没有 `rules.yaml`、没有
  `gate.yaml`、没有 `bootstrap.yaml`、用例未声明 `tables`。

页面上「数据集与契约」面板会逐项显示 `suite.yaml` / `golden` / 查询文件 / `engines/*.yaml` /
`rules.yaml` / `gate.yaml` / `bootstrap.yaml` 的就绪状态；`bootstrap.yaml` 为 OK 时即可展开
「装载数据」：填/选数据目录（ETL 仓库根目录，`dataDir` 与 `etlRepo` 页面提交同一个值）→ 勾选步骤 → 一键装载 → 实时日志 → 完成后自动刷新就绪状态。
原生目录选择对话框由后端在运行后端的本机桌面弹出（`scripts/native_dialog.ps1`）；后端必须由本机
交互式终端启动，否则对话框不可见。

---

## 4. 不要做的事

- 不要在 Java 里按引擎名或 pack 名写 `if` / 白名单；需要差异时用配置或 SPI。
- 不要在 `suite.yaml` 之外维护表清单（血缘表节点只读 `tables`）。
- 不要把明文密码写进 `engines/*.yaml`、`bootstrap.yaml` 或 Git；只写 `${ENV:default}`。
- 不要把被测引擎自己的输出当 golden 来源；`make_golden.py` 会拒绝 `candidate:*`。
- 不要用页面在线编辑契约；契约的评审、diff、回滚都走 git + YAML。
