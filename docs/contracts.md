# 契约

> Owner：M1 ｜ 更新：2026-12-22 ｜ 状态：**v1.2（v1.0 冻结后只做加法）**
> 冻结：W1 D2 → v0.1，**2026-12-10 → v1.0**。冻结后修改走本文第 8 节。
> v1.1 增量：`QueryResult.evidenceSource`、`suite.yaml` 的 `key`、§9.1.1 差异视图、§9.7 断言口径。均为新增字段 / 新增段落，未改既有语义。
> v1.2 增量（P0 可扩展性）：`QueryExecutor.engineType()` 与 `QueryRequest.engine` 改为字符串（删除 `EngineType` / `QueryLanguage` 枚举）；`suite.yaml` 新增 `tables`、`language` 可省略、引擎名不再有白名单；`engine.yaml` 的 `type` 可为 `JDBC` 或任意 SPI 实现类型；`rules.yaml` 可选 `engine`；§7 新增一键装载与桌面动作端点。均为字段放宽/新增，未改既有语义；扩展步骤见 [extending.md](extending.md)。

契约先行是 4 人并行的前提。引擎 owner 只依赖本文与 `executor/spi`，不互相等代码。

## 1. 契约清单

| 契约 | Owner | 形式 | 冻结 |
|---|---|---|---|
| `QueryExecutor` | M1 | Java 接口 | D2 v0.1 / D5 v1.0 |
| `SchemaIntrospector` | M1 | Java 接口 | D2 v0.1 |
| `QueryRequest` / `QueryResult` | M1 | Java record | D2 v0.1 / D5 v1.0 |
| `suite.yaml` | M1 | YAML schema | D3 |
| `engine.yaml` | M1 | YAML schema | D3 |
| `rules.yaml` | M2 | YAML schema | D5 |
| `gate.yaml` | M1 | YAML schema | D5 |
| fixture JSON（`recorded/`、`dev/`） | M3 | JSON schema | D3 |
| REST API / `ApiError` | M1 | HTTP + JSON | D5 |
| `Issue` 状态机 | M1 | 状态枚举（4 态） | D5 |
| `Lineage` schema | M4 | 节点/边 | D7 |
| `ComparisonEngine` | M2 | Java 接口 + DTO | D5 |
| `RunOrchestrator` | M3 | Java 接口 + 状态机 | D5 |
| `LineageService` | M4 | Java 接口 + DTO | D7 |
| golden JSON | M1 | JSON schema | D3 |
| 前端读侧 DTO | M1 | JSON | D5 |

## 2. QueryExecutor

```java
public interface QueryExecutor {
    String engineType();          // 大写，与 engine_profile.type 对应，例如 "JDBC"
    QueryResult execute(QueryRequest request);
}
```

语义：

- 输入只读查询；实现不得执行 DDL/DML。
- 超时到点必须取消并抛 `QueryExecutionException`。
- 超过 `maxRows` 时截断，置 `truncated=true`，不报错。
- 结果保持数据库返回的列顺序与行顺序；排序由查询自己保证。
- 不在这里做 NULL/浮点归一化。

引擎类型与查询语言都是**字符串**，不再是固定枚举：`engine_profile.type` 决定路由到哪个
`QueryExecutor` Bean（`CaseRunner` 按 `engineType()` 收集），`engine_profile.language` 决定查询语言。
内置类型：`JDBC`（通用 JDBC，任意 JDBC 数据库零代码接入）、`HIVE`、`NEO4J`、`FIXTURE`（回放用）。
新增一种非 JDBC 类型只需加一个 `QueryExecutor` 实现类并声明 Bean，不改平台代码。

### QueryRequest

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `caseId` | string | 是 | 例如 `B01` |
| `engine` | string | 是 | 目标引擎名（`engine_profile.name`，小写） |
| `language` | string | 是 | 查询语言，如 `SQL` / `CYPHER`；来自实现声明或引擎配置 |
| `body` | string | 是 | 查询正文 |
| `parameters` | map | 否 | 值允许 `null`；缺失的可选参数由执行器按语言补 `null` |
| `timeoutMs` | int | 否 | 0 表示用平台默认 |
| `maxRows` | int | 否 | 0 表示用平台默认 |

### QueryResult

| 字段 | 类型 | 说明 |
|---|---|---|
| `columns` | list<string> | 列名，保持顺序 |
| `rows` | list<list<object>> | 行数据，元素允许 `null` |
| `elapsedMs` | long | 执行耗时，不含比较 |
| `truncated` | boolean | 是否因行数上限截断 |
| `evidenceSource` | string | **v1.1 新增**，`LIVE` / `RECORDED` / `SYNTHETIC`，默认 `LIVE` |

`evidenceSource` 说明：

- 执行器必须如实标记。连真实库执行 → `LIVE`；回放 `fixtures/recorded/` → `RECORDED`；测试假数据 → `SYNTHETIC`。
- 平台把它写进 `test_result.evidence_source`。Gate 据此判定：全部 `LIVE` 才可能 `PASS`；出现 `RECORDED` 最多 `WARN`；出现 `SYNTHETIC` 直接 `BLOCK`。
- 四参数构造器保留，等价于 `LIVE`，因此 v1.0 的实现无需改动。

## 3. suite.yaml

```yaml
suite:
  id: movie-dw
  dataset: movie_dw
  version: "20261202"
  defaults:
    tolerance: 1e-6
    severity: HIGH
    timeoutMs: 60000
    maxRows: 10000
  cases:
    - queryId: B01
      title: 年度电影数
      tier: core
      severity: HIGH
      owners: [M2, M3, M4]
      params: { year_from: 1900, year_to: 2030 }
      tables: [product, review, entity]
      output: [year, entity_count]
      key: [year]
      golden: golden/B01.json
      implementations:
        - { engine: postgres, language: SQL, file: queries/postgres/B01.sql }
        - { engine: hive, language: SQL, file: queries/hive/B01.sql }
        - { engine: neo4j, language: CYPHER, file: queries/neo4j/B01.cypher }
        - { engine: mysql, file: queries/mysql/B01.sql }     # 任意新引擎；language 可省略
```

| 字段 | 说明 |
|---|---|
| `tier` | `core` / `coverage` / `showcase` |
| `severity` | `CRITICAL` / `HIGH` / `MEDIUM` / `LOW` |
| `tolerance` | 浮点相对/绝对容差，默认 `1e-6` |
| `params` | 查询参数；必须与 golden 的 `params` 一致 |
| `tables` | **v1.2 新增**，该用例读的逻辑表名（`^[A-Za-z_][A-Za-z0-9_]*$`，去重）；血缘 `TABLE` 节点与 `COVERS` 边由它生成，替代原 `MovieTables` 硬编码 |
| `output` | 输出列顺序；必须与 golden 的 `columns` 一致 |
| `key` | 行标识列，必须在 `output` 内；差异视图按它把不同引擎的同一行对齐。单行结果写 `key: []` |
| `file` | 相对 pack 根目录的路径 |
| `golden` | 相对 pack 根目录的 golden 文件；缺失时运行标记 `SKIPPED` |
| `goldenVariants` | 同一用例的备选 golden，例如 `B03` 的 `quarter` |
| `implementations` | 为空表示尚未实现，运行时 `SKIPPED` |
| `implementations[].engine` | **v1.2 放宽**：`^[a-z0-9][a-z0-9_-]*$`，必须是同 pack `engines/` 下声明过的引擎 |
| `implementations[].language` | **v1.2 可选**：省略时沿用 `engines/<engine>.yaml` 的 `language`；写了必须与之一致（大小写不敏感） |

**为什么用文件引用而不是内联正文**：避免 YAML 膨胀、减少合并冲突、让每个引擎 owner 独立改自己的文件。

## 4. engine.yaml

```yaml
engine:
  name: postgres
  type: JDBC              # JDBC（任意 JDBC 库）| HIVE | NEO4J | 任意 SPI 实现类型（大写字符串）
  language: SQL           # SQL | CYPHER | 其它自由字符串（大写透传）
  dialect: postgres
  dataset: movie_dw_sample
  url: jdbc:postgresql://localhost:5432/movie_dw_sample
  username: datatrust
  password: ${POSTGRES_PASSWORD}     # 占位符：${ENV} 或 ${ENV:default}
  readOnly: true
  timeoutMs: 60000
  maxRows: 10000
```

> 示例里的库名是 `movie_dw_sample`（验收用的抽样库），不是全量 `movie_dw`。
> 原因见 `runbook.md` §2.1：golden 来自 `sample.sqlite`，两边必须同源。

Neo4j 用 `uri: bolt://localhost:7687`，无 `dialect`（`packs/movie-dw/engines/neo4j.yaml`：
`uri: ${DATATRUST_NEO4J_URI:bolt://localhost:7687}`、`password: ${DATATRUST_NEO4J_PASSWORD:datatrust123}`）。

- **v1.2**：`type` 不再有白名单。`type: JDBC` 路由到通用 `JdbcQueryExecutor`，新 JDBC 数据库只写 YAML；
  非 JDBC 类型由后端 `QueryExecutor` SPI 实现类的 `engineType()` 匹配。
- 校验只要求：`name`、`type`、`language` 非空，`readOnly: true`，`url` 或 `uri` 至少一个。
- 密码只允许环境变量占位符，不写明文；数据库只保存占位符原文（`passwordRef`）。
  `POSTGRES_PASSWORD` 未设置时回退 `datatrust.target.postgres-password`（默认 `datatrust`）；
  `${ENV:default}` 未设置时用显式默认值。
- `readOnly` 必须为 `true`，否则拒绝注册。
- Hive 额外有 `demoMode: live | fixture`；`fixture` 表示回放 `fixtures/recorded/`，证据来源记为 `RECORDED`。
- 引擎名（`name`）小写，且与文件名一致；启动时 `EngineRegistry` 幂等 upsert 进 `engine_profile`。

## 5. rules.yaml

```yaml
pack:
  id: movie-dw
  version: 1.0.0
rules:
  - id: PK_review_review_id
    type: UNIQUENESS
    target: review
    params: { columns: [review_id] }
    severity: CRITICAL
```

| `type` | `params` | 语义 |
|---|---|---|
| `UNIQUENESS` | `columns` | 列组合唯一，NULL 不参与 |
| `FOREIGN_KEY` | `childColumns`, `parentTable`, `parentColumns` | 孤儿检测 |
| `NULL_RATE` | `maxRate` | 空值比例 ≤ 阈值 |
| `VALUE_RANGE` | `min`, `max`, `allowed` | 值域/枚举 |

- `target` 为 `table` 或 `table.column`。
- 复合主键必须写全列，例如 `[entity_id, genre_id, source]`。
- 规则只读，不修改数据。
- **v1.2 可选 `engine`**：规则在哪个引擎上执行，缺省 `postgres`；必须是同 pack `engines/` 声明过的
  **JDBC** 引擎（断言走 `JdbcConnections`）。`movie-dw` 的 24 条规则未写 `engine`，即跑在 `postgres` 上。

## 6. gate.yaml

```yaml
gate:
  policy:
    requireAllPass: true             # 全部实现都有执行结果才允许 PASS
    blockOnCaseFailure: true         # 100% 验收口径：任一未豁免失败 → BLOCK
    blockOnCriticalAssertion: true
    blockOnCoreQueryFailure: true    # 保留字段：当前用例没有 core/optional 分级，不参与判定
    warnOnAcceptedOnly: true         # 只有已接受豁免才允许 WARN
    warnOnFixtureOnly: true
    warnPerformanceRegression: 0.20  # 保留字段：当前没有性能观测数据，不参与判定
    ignoreSeverity: [LOW]
  exitCodes: { PASS: 0, WARN: 0, BLOCK: 1 }
```

运行时由 `GatePolicyLoader` 读取 `packs/<packId>/gate.yaml`（packId 来自本次运行所属套件的快照 `source`），
每次 `POST /api/gates/evaluate` 或运行收尾判定都会重新加载；实际使用的策略连同 `source`
写入 `gate_result.policy` 并在 `GateView.policy` 返回。文件缺失或定位不到 pack 时回落内置默认策略
（`source: "built-in defaults"`，取值与上表一致）；文件存在但字段未知、类型错误或取值非法时判定直接报错，
不会静默忽略。

| 开关 | 生效方式 |
|---|---|
| `requireAllPass` | `true`：有实现没有执行结果（`SKIPPED` 不算）→ `BLOCK`；`false`：不再因此阻断（套件无用例仍 `BLOCK`） |
| `blockOnCaseFailure` | `true`：未豁免的 `FAIL` / `ERROR` → `BLOCK`；`false`：降级为 `WARN` |
| `blockOnCriticalAssertion` | `true`：`CRITICAL` 断言失败 → `BLOCK`；`false`：降级为 `WARN` |
| `warnOnAcceptedOnly` | `true`：已 `ACCEPTED` 豁免的失败 → `WARN`；`false`：视为通过，不产生理由 |
| `warnOnFixtureOnly` | `true`：`RECORDED` 证据 → `WARN`；`false`：不产生告警 |
| `ignoreSeverity` | 列出的断言严重级别失败时完全忽略（不产生理由，不影响判定） |
| `blockOnCoreQueryFailure` / `warnPerformanceRegression` | 只解析并写入策略快照，暂不参与判定 |

> `WARN` 不能掩盖失败，只记录已接受（`ACCEPTED`）的告警或显式豁免；`SYNTHETIC` 证据始终 `BLOCK`，不受任何开关影响。
> `gate_result` 另存 `score`（0–100 质量分）与 `label`（展示文案），只用于 UI/报告展示，不参与 `PASS/WARN/BLOCK` 判定。
> `exitCodes` 随策略快照保存，供 CI 按判定结果取退出码（`PASS` / `WARN` / `BLOCK`）。

`warnOnFixtureOnly` 的判定依据是 `test_result.evidence_source`：

| 值 | 含义 | Gate |
|---|---|---|
| `LIVE` | 运行期真实连接引擎执行 | 正常判定 |
| `RECORDED` | 回放真实引擎录下的 fixture | 触发 `warnOnFixtureOnly` |
| `SYNTHETIC` | 从 golden 复制，仅用于开发 | **不得进入验收运行** |

## 7. REST API

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api` | 服务信息与存活状态（`{name, version, status}`），不访问数据库 |
| GET | `/api/engines` | 已注册引擎（来自 pack，启动时自动导入） |
| ~~POST~~ | ~~`/api/engines`~~ | **v1 不实现**：pack 是唯一配置来源 |
| ~~POST~~ | ~~`/api/engines/{id}/test`~~ | **v1 不实现**：连接自检由执行器单测覆盖 |
| ~~POST~~ | ~~`/api/datasets/import`~~ | **v1 不实现**：数据集随套件导入创建，由 `POST /api/suites/import` 取代 |
| ~~GET~~ | ~~`/api/datasets/{id}/schema`~~ | **v1 不实现**：查询契约目录改由 `GET /api/suites/{id}/cases` 提供 |
| POST | `/api/suites/import?packId=movie-dw` | 导入套件（幂等；`packId` 缺省时按目录里唯一的 pack 决定，多个则要求显式指定） |
| GET | `/api/packs` | `packs/` 下所有契约包的就绪检查：suite.yaml、golden、查询实现、rules.yaml、engines/*.yaml、bootstrap.yaml 与导入状态 |
| GET | `/api/packs/{id}` | 单个契约包的就绪检查 |
| GET | `/api/packs/{id}/bootstrap` | **v1.2 新增**：一键装载计划（`available`、`description`、`steps[]`、`defaultDataDir`、`defaultEtlRepo`、`latestJob`、`message`） |
| POST | `/api/packs/{id}/bootstrap` | **v1.2 新增**：启动异步装载任务（body 可省略：`{dataDir?, etlRepo?, steps?, force?}`）；返回 `jobId`；同 pack 已有运行中任务 → 409，未知步骤/不存在目录 → 400，无 `bootstrap.yaml` → 400 |
| GET | `/api/packs/{id}/bootstrap/jobs/{jobId}` | **v1.2 新增**：装载任务状态与日志（`status: RUNNING/SUCCEEDED/FAILED`、`exitCode`、`log` 保留尾部 200k 字符、`truncated`、`command`） |
| POST | `/api/system/choose-directory` | **v1.2 新增**：在本机桌面弹出原生目录选择框（body：`{title?, initialDir?}`）；返回 `{selected, path?}`，取消时 `selected=false` |
| POST | `/api/system/choose-file` | **v1.2 新增**：原生文件选择框（body：`{title?, initialDir?, filter?}`），返回同上 |
| POST | `/api/system/open-directory` | **v1.2 新增**：在系统文件管理器中打开目录（body：`{path}`）；不存在 → 400 |
| GET | `/api/suites` | 套件列表 |
| GET | `/api/suites/{id}/cases` | 套件里的查询契约目录（含 engines / owners / golden / params / tables） |
| POST | `/api/runs` | 触发运行（202） |
| GET | `/api/runs` | 最近运行 |
| GET | `/api/runs/{id}` | 运行状态（摘要 + 进度 + 结果计数） |
| GET | `/api/runs/{id}/results` | 结果 |
| GET | `/api/runs/{id}/cases/{caseId}/rows` | 已保存的查询行或当前参考文件（见 §9.6） |
| GET | `/api/runs/{id}/diff` | 差异 |
| GET | `/api/runs/{id}/assertions` | 数据可靠性断言结果 |
| POST | `/api/runs/{id}/cancel` | 取消运行 |
| GET | `/api/reports/{runId}` | 导出单次运行报告（`?format=json\|md`，默认 `json`；带 `Content-Disposition: attachment; filename="datatrust-run-<id>.<format>"`） |
| GET | `/api/issues` | 问题列表 |
| POST | `/api/issues` | 人工登记问题（201） |
| GET | `/api/issues/{id}` | 问题详情 |
| GET | `/api/issues/{id}/events` | 问题状态流转记录（按时间正序） |
| PATCH | `/api/issues/{id}` | 状态流转 |
| GET | `/api/lineage/{nodeId}/impact` | 影响分析（`maxDepth` 默认 6，非负整数，否则 400） |
| GET | `/api/lineage/coverage/{suiteId}` | 套件的契约 × 引擎覆盖矩阵（`covered` / `status` / `resultId`） |
| GET | `/api/lineage/mermaid/{suiteId}` | 套件血缘的 Mermaid `flowchart LR` 定义（`text/plain`） |
| POST | `/api/gates/evaluate` | Gate 评估（同时同步问题台账） |
| GET | `/api/gates/{runId}` | 读取最近一次 Gate 结论 |
| POST | `/api/observations/import` | 导入性能数据 |
| GET | `/api/compare` | 质量/性能对比 |
| GET | `/api/packs/movie-dw/query-draft` | 查询草稿功能开关（`{enabled}`，见下「查询草稿」） |
| POST | `/api/packs/movie-dw/query-draft` | 生成查询草稿并下载 ZIP（见下「查询草稿」） |

> 2026-12-11 已实现：`/api/suites`、`/api/runs`、`/api/issues`、`/api/gates` 四组，含前端读侧需要的 `cases`、`assertions`、`events` 三个子资源。其余端点等对应模块交付。
> 2026-12-21 已实现：`/api/lineage/coverage/{suiteId}` 与 `/api/lineage/mermaid/{suiteId}`；`/api/runs/{id}/assertions` 在运行收尾（`AcceptanceService.onRunFinished`）时由 `AssertionService` 按 `rules.yaml` 写入 24 条结果。
> 2026-12-22 已实现（P0）：`/api/packs/{id}/bootstrap`、`/api/packs/{id}/bootstrap/jobs/{jobId}`、`/api/system/choose-directory`、`/api/system/choose-file`、`/api/system/open-directory`。原生对话框仅支持 Windows 本机桌面（其它系统返回 400），后端需从交互式终端启动；`POST /api/packs/{id}/bootstrap` 以仓库根为工作目录调用 `scripts/run_bootstrap.py`，不直接操作容器。
>
> 前端「数据集与契约」面板只显示一个「数据目录（ETL 仓库根目录）」输入框与「选择目录」按钮，提交时 `dataDir` 与 `etlRepo` 填同一个值（接口仍分别接受两个字段）；目录选择使用现代 `IFileOpenDialog`（`FOS_PICKFOLDERS`）。`/api/system/open-directory` 接口保留，但页面不再提供「打开目录」按钮。
> 2026-12-22 已实现（A2）：`/api/reports/{runId}?format=json|md`，见 §9.8。每次导出都按当前数据重新渲染并覆盖 `report` 表中同一 `(run_id, format)` 行；未知运行 → 404 `NOT_FOUND`，非法 `format` → 400 `INVALID_REQUEST`（`details.allowed = ["json", "md"]`）。
> 2026-12-24 已补齐 OpenAPI：全部端点在 Swagger UI（`/swagger-ui.html`）与 OpenAPI JSON（`/api-docs`）中都有标签、摘要、说明、参数说明与成功/错误响应示例；错误模型与错误码以下文「错误模型」为准。

### 查询草稿

仅适用于 movie-dw 的只读 LIVE 配置。无需模型即可使用原有导入、运行、Gate 和报告接口。

| 方法 | 路径 | 返回 |
|---|---|---|
| GET | `/api/packs/movie-dw/query-draft` | 仅返回 `{"enabled":true}` 或 `{"enabled":false}`，表示后端是否配置密钥与模型 |
| POST | `/api/packs/movie-dw/query-draft` | 成功返回内存中的 `application/zip`，校验、模型或预检失败返回 HTTP 400 与 `INVALID_REQUEST` |

请求示例

```json
{"requirement":"统计电影总数，按作品 ID 去重，输出 movie_count","engines":["postgres","hive","neo4j"]}
```

- 需求 1 至 1000 字，至少选一个引擎且不可重复。后端只向 DeepSeek 提交需求、固定生成规则及实时结构与白名单相交后的标识符和允许的连接关系。不得在需求中输入敏感数据。无抽样、无连接配置传输。每次提交调用一次模型，超时 45 秒，失败不自动重试。
- 严格解析 JSON 的 `title`、`columns`、`keys`、`queries`。每个引擎一条只读 SELECT 或 MATCH，输出别名和顺序一致，必须有 LIMIT 1 至 500。多行需按比较键稳定排序。仅支持简单聚合、过滤和白名单内连接，最多四次 JOIN 或四跳。所有语句通过校验后逐库 EXPLAIN，单次 15 秒，预检不执行被测查询，也无法证明业务语义正确。
- ZIP 含 `queries/<engine>/<id>.sql` 或 `.cypher`、`suite.yaml` 片段与 `README.md`。表依赖取自解析结果，仅选 Neo4j 时使用标签与关系名。草稿没有运行记录，不写 pack、不生成 Golden、不导入、不触发 Gate。核对血缘和口径后复制文件，追加用例到 suite.cases，按 golden 路径提供独立参考值后再校验、导入。禁止用被测查询的输出充当 Golden。

### 错误模型

所有非 2xx 响应都返回 `ErrorResponse`（`com.example.datatrust.web.dto.ErrorResponse`），由 `GlobalExceptionHandler` 统一输出；`code` 取自 `ErrorCode`：

```json
{
  "code": "INVALID_REQUEST",
  "message": "缺少 runId 字段",
  "details": {},
  "traceId": "6f1c2a9b"
}
```

| 错误码 | HTTP | 场景 |
|---|---|---|
| `INVALID_REQUEST` | 400 | 参数/请求体校验失败、`packId` 非法、非法 `format` / `status`、参数类型不匹配、原生对话框在非 Windows 系统调用 |
| `INVALID_SUITE` | 400 | `suite.yaml` 校验失败，`details.problems` 列出问题 |
| `NOT_FOUND` | 404 | 资源不存在（运行、套件、问题、装载任务、Gate 结论、报告对应运行） |
| `PACK_NOT_FOUND` | 404 | 找不到契约包（`packs/<id>` 不存在或 `packs/` 下没有可用契约包） |
| `STATE_CONFLICT` | 409 | 状态冲突（同一契约包已有运行中的装载任务、非法问题状态流转） |
| `CONTRACT_VIOLATION` | 422 | 契约不满足（如缺少 golden，`details.caseId` / `path`） |
| `INTERNAL` | 500 | 未预期错误（含找不到装载/对话框脚本、原生对话框超时） |

> 执行器超时不是 HTTP 错误码：查询超时按结果状态 `ERROR` 记录（`DATATRUST_EXECUTOR_TIMEOUT_MS` 见 `docs/runbook.md`）。

## 8. 变更流程

1. 在 `docs/rfcs/` 写 RFC：动机、影响、迁移、回滚（模板见 `docs/rfcs/README.md`）。
2. M1 批准；涉及多模块需相关 owner 同意。
3. 先改契约与测试，再改实现。
4. 在 PR 描述中标注 `contract-change`。
5. 更新本文与模块 README。

**兼容性**：字段只增不改；枚举新增值兼容，删除/重命名是破坏性变更。

## 9. v1.0 端口契约（三个深度块）

三个深度块各暴露一个 Java 端口，M1 的组装层只依赖端口，不依赖实现。

### 9.1 ComparisonEngine（M2）

```java
public interface ComparisonEngine {
    ComparisonOutcome compare(ComparisonInput input);
}

public record ComparisonInput(
        String caseId,
        List<String> columns,
        List<List<Object>> expected,
        List<List<Object>> actual,
        CompareOptions options
) {}

public record CompareOptions(
        double tolerance,        // 默认 1e-6
        boolean ignoreRowOrder,  // 默认 true
        boolean mapByColumnName, // 默认 true
        NullPolicy nullPolicy    // NULL_EQUALS_NULL / NULL_AS_VALUE
) {}

public record ComparisonOutcome(
        boolean pass,
        String resultHash,
        Diff diff,
        long elapsedMs
) {}

public record Diff(
        List<RowDiff> missing,
        List<RowDiff> extra,
        List<FieldDiff> mismatched,
        Integer expectedRows,
        Integer actualRows
) {}
```

语义：

- `expected` 与 `actual` 均视为多重集，重复行按次数比较。
- 浮点按 `|a-b| <= tolerance * max(1, |a|, |b|)`。
- `-0.0` 与 `0.0` 相等；`NaN` 只与 `NaN` 相等。
- 差异保留原始值，便于前端定位。
- 纯函数，无数据库依赖，可单测。

持久化到 `test_result.diff` 的 JSON 形状（M2 写入，比较层原样给出 `Diff`）：

```json
{
  "missing": [{ "row": [1900, 5], "count": 1 }],
  "extra": [{ "row": [1900, 7], "count": 1 }],
  "mismatched": [{ "rowIndex": 12, "column": "entity_count", "expected": 5, "actual": 7 }],
  "expectedRows": 126,
  "actualRows": 126
}
```

`test_result.actual` 保存按契约列顺序对齐后的实际行（`[[1900, 5], ...]`），`ERROR` / `SKIPPED` 时为 `null`。
两列都不参与 Gate 判定，只用于差异页定位；证据本身仍是 `test_result` 的状态与哈希。

### 9.1.1 差异视图（`GET /api/runs/{id}/diff`）

差异视图是**按用例聚合**的只读组装，不落库：`CaseDiffComposer` 读同一用例的各引擎
`test_result.actual`，按 `suite.yaml` 的 `key` 列对齐，与 golden 并排输出。

```json
[
  {
    "caseId": "B01",
    "title": "年度电影数",
    "diff": {
      "caseId": "B01",
      "goldenVersion": "20261202-sample",
      "columns": ["year", "entity_count"],
      "key": ["year"],
      "summary": { "matched": 118, "missing": 4, "extra": 2, "mismatch": 7, "total": 131 },
      "rows": [
        {
          "key": "2002",
          "year": 2002,
          "status": "MISMATCH",
          "golden":   { "year": 2002, "entity_count": 1327 },
          "postgres": { "year": 2002, "entity_count": 1327 },
          "hive":     { "year": 2002, "entity_count": 1326 }
        }
      ],
      "unavailable": { "neo4j": "neo4j 执行器尚未交付" }
    }
  }
]
```

- `status` 取值 `MATCH / MISSING / EXTRA / MISMATCH`：golden 没有该行 → `EXTRA`；某引擎缺该行 → `MISSING`；
  单元格不同 → `MISMATCH`。优先级 `EXTRA > MISSING > MISMATCH > MATCH`。
- 缺行时对应引擎字段为 `null`。
- `rows` 只放前 10 条非 `MATCH` 行；全 `MATCH` 的用例整条不返回（没有差异就不占页面）。
- `unavailable` 列出 `ERROR` / `SKIPPED` 的引擎及原因；这些引擎不参与该用例的判定，
  避免「一个引擎挂了 → 整页显示全部缺失」的误读。
- 相等判断统一走 `compare/ValueEquality`，与比较引擎同一份规则：`null` 只等于 `null`、
  数值按容差、其余按 `trim + lowercase`。两边规则必须一致，否则会出现
  「Gate 说 PASS、差异页说 MISMATCH」。
- 前端 `frontend/src/data/adapters.js` 的 `toDiffs` 按这个形状渲染；字段缺失时降级为空态，不伪造差异。

### 9.2 RunOrchestrator（M3）

```java
public interface RunOrchestrator {
    void submit(long runId);
    void cancel(long runId);
    RunProgress progress(long runId);
}

public record RunProgress(
        long runId,
        RunState state,
        int completed,
        int total,
        Instant updatedAt
) {}

public enum RunState { PENDING, RUNNING, SUCCESS, FAILED, CANCELLED }
```

语义：

- `submit` 幂等：同一 `runId` 重复调用不重复执行。
- 单条用例 `ERROR` 不改变整体 `SUCCESS`，只记录该条状态。
- 重试 2 次后进 DLQ，`state=FAILED`。
- `cancel` 后 5 秒内 `state=CANCELLED`。
- 进度 `completed/total` 单调递增。
- M3 交付前，组装层注册一个兜底实现（`OrchestratorAutoConfiguration`）：不执行查询，直接把运行置为 `FAILED` 并写 `summary.reason=ORCHESTRATOR_NOT_IMPLEMENTED`。不伪造成功，避免产生虚假证据。（M3 已交付 `JmsRunOrchestrator`，兜底自动失效，见 [`orchestration.md`](orchestration.md)。）

**单条执行不要自己写。** 编排层遍历用例时调用组装层已交付的原子步骤：

```java
CaseOutcome run(TestRun run, TestSuite suite, QueryCase queryCase, String engine);
```

它负责：组装计划（`CasePlanner`）→ 找执行器 → 执行 → 按契约列对齐（`ResultAlignment`）→ 比较 → 写 `test_result`（`ResultRecorder`）。
返回值 `CaseOutcome.status` 是 `PASS / FAIL / ERROR / SKIPPED`，可直接用于更新进度。
所有失败都落成一条 `ERROR` 结果，不抛异常，所以单条失败不会中断整次运行。
`ResultRecorder` 是 `test_result` 的唯一写入入口；编排层不要直接 save 这张表。

### 9.3 LineageService（M4）

```java
public interface LineageService {
    CoverageMatrix coverage(long suiteId);
    ImpactResult impact(String nodeKey, int maxDepth);
    String toMermaid(long suiteId);
}

public record CoverageMatrix(
        List<String> contracts,
        List<String> engines,
        Map<String, Map<String, CoverageCell>> cells
) {}

public record ImpactResult(
        String root,
        List<LineageNodeView> nodes,
        List<LineageEdgeView> edges,
        boolean truncated
) {}
```

节点 kind：`contract / impl / run / diff / finding / gate / table`。
边 kind：`COVERS / EXECUTES / PRODUCES / RAISES / BLOCKS`。

语义：

- `nodeKey` 形如 `contract:B05`、`table:product`。
- 影响分析只向下游走；有环时去重，不重复访问。
- `maxDepth` 默认 6，超过置 `truncated=true`。
- 表（`table:*`）是背景输入，不作为证据链主方向。

HTTP 映射（`web/LineageController`）：`GET /api/lineage/coverage/{suiteId}` → `coverage`；
`GET /api/lineage/mermaid/{suiteId}`（`text/plain;charset=UTF-8`）→ `toMermaid`；
`GET /api/lineage/{nodeId}/impact?maxDepth=6` → `impact`（`maxDepth` 非数字或负数返回 400 `INVALID_REQUEST`）。

### 9.4 golden JSON（M1 提供，M2 消费）

```json
{
  "caseId": "B01",
  "goldenVersion": "20261202-sample",
  "recordedAt": "2026-12-02T00:00:00Z",
  "source": "etl-bench",
  "sourceDb": "data/sample.sqlite",
  "params": { "year_from": 1900, "year_to": 2030 },
  "columns": ["year", "entity_count"],
  "rowCount": 120,
  "rows": [[1900, 1], [1903, 1]]
}
```

- `rows` 是数组，顺序与 `columns` 一致；行序允许乱序，比较层负责多重集。
- `params` 必须与 `suite.yaml` 同用例的参数一致；改参数必须换 golden。
- `variant` 只在同一用例有多个 golden 时出现（`B03.quarter`、`B14.series`）。
- `goldenVersion` 变化必须在运行记录里留痕（`test_result.golden_version`）。
- 来源固定为 ETL bench，由 `scripts/import_golden.py` 转换；不手改数值。

### 9.5 Issue 状态机（M1，4 态）

```text
OPEN ──确认并开始处理──> FIXING ──复测通过──> CLOSED
  │                        │                   │
  ├──误报/重复─────────────┼──────────────────>│
  ├──决定不修──────────────┴──> ACCEPTED       │
  │                                            │
  └<──────────── 回归再次失败 ─────────────────┘
```

| 状态 | 含义 | 进入条件 |
|---|---|---|
| `OPEN` | 新发现，未处理 | 运行出现 FAIL/ERROR，自动建单 |
| `FIXING` | 已确认，处理中（含定性、修复、等待复测） | 人接手，关联负责人/分支/提交 |
| `CLOSED` | 已关闭 | 复测通过，或确认误报/重复 |
| `ACCEPTED` | 已豁免 | 团队正式接受风险，不修 |

- 去重键：`(suiteId, caseId, engine, contractVersion)`。
- 每次流转写 `issue_event`；`FIXING` 期间的定性、提交、复测信息写 `detail` JSON 或 `issue_event.note`。
- 运行 PASS 时，`OPEN`/`FIXING` 自动转 `CLOSED`，并在 `issue_event` 记录 runId。
- 运行 FAIL 时，只有 `CLOSED` 自动重开为 `OPEN`；`ACCEPTED` 保持豁免，除非人工重新评估。
- 非法流转返回 409。

人工登记（`POST /api/issues`）：`title` 必填（≤200 字符），`severity` 缺省 `MEDIUM`，`caseId` 必须是已导入套件里的 `queryId`（否则 400），`engine` 限 `postgres / hive / neo4j`，`runId` 可选（提供时校验存在并写入首次/最近运行与契约版本）。人工单**不写 `dedup_key`**，因此 `IssueReconciler` 不会自动关闭它；登记同时写一条 `issue_event`（`fromStatus=null → OPEN`，`note=人工登记`）。

自动建单 / 自动关闭已由 `IssueReconciler` 实现，入口是 `AcceptanceService.onRunFinished(runId)`（先同步问题台账，再判定 Gate）。M3 在编排收尾时调用这一个方法即可；`POST /api/gates/evaluate` 也走同一入口。当前只处理 `CONFORMANCE` 层结果，断言层待 `assertion_result` 落地后复用同一套规则。

### 9.6 前端读侧 DTO（M1）

页面通过 REST API 读取测试结果，验收结论和差异由后端计算。数据映射见 `frontend/src/data/adapters.js`，加载逻辑见 `frontend/src/data/usePlatform.js`。

| 页面 | 数据来源 |
|---|---|
| 测试报告（首页） | `GET /api/runs`、`GET /api/issues`、`GET /api/gates/{runId}` |
| 运行记录 | `GET /api/runs`、`GET /api/runs/{id}/results` |
| 结果对比 | `GET /api/runs/{id}/diff`、`GET /api/runs/{id}/cases/{caseId}/rows` |
| 质量检查 | `GET /api/runs/{id}/results`、`/assertions`、`GET /api/gates/{runId}` |
| 问题跟踪 | `GET /api/issues`、`POST /api/issues`、`GET /api/issues/{id}/events`、`PATCH /api/issues/{id}` |
| 覆盖分析 | `GET /api/suites/{id}/cases`、`/runs`、`/results`、`/issues`、`/gates/{runId}`、`GET /api/lineage/mermaid/{id}` |
| 数据管理 | `GET /api/packs`、`GET /api/packs/check`、`POST /api/suites/import`、`POST /api/packs/bootstrap` |

查询明细接口必填 `source`。传数据库名称时读取该次运行已保存的查询行，仅支持有实际数据的 PASS 或 FAIL 记录。传 `golden` 时读取当前数据包的参考文件，历史测试时的文件内容可能已经变更。两种方式都不会执行查询。分页从 `offset=0` 开始，`limit` 默认为 500，允许 1 至 500。响应包含 `caseId, source, goldenVersion, columns, rows, total, offset, truncated`。其中 `total` 为可浏览的记录数，`truncated` 表示查询存储时是否截断。参数越界返回 400，找不到数据返回 404，实际行宽与列定义不符返回 409。

`RunSummary` 在基础字段外补充 `suiteName`、`gate`、`passed`、`failed`、`error`、`passedCases`、`failedCases`、`errorCases`、`engines`，运行列表不需要再逐条查详情。其中 `passed/failed/error` 按查询实现项（`test_result` 行）汇总，`passedCases/failedCases/errorCases` 按契约用例汇总（用例的全部实现项均为 `PASS` 才算通过；任一 `FAIL` 记失败，否则任一 `ERROR` 记错误），前端不得把实现项计数除以用例总数。`GET /api/runs/{id}/diff` 返回 `{caseId, title, diff}`，按用例聚合，`diff` 形状见 §9.1.1；没有差异时返回空数组，前端显示空态。

后端尚未提供的字段一律降级显示（`—` 或空态），不在前端伪造数据。

### 9.7 断言层口径（M2 规则，M1 执行器）

断言回答的是「这份数据本身可不可信」，与「三个引擎算得对不对」是两条独立的证据线。
因此**断言只对规范库跑一次**（PostgreSQL 上的 `movie_dw_sample`），不对每个引擎各跑一遍。

由此定下三条边界，写在这里是为了避免实现时反复：

1. **`assertion_result` 没有 `engine` 列，v1 也不加。** 一条规则的结果属于「这次运行的数据」，
   不属于某个引擎；加 `engine` 只会让 24 条变成 72 条，而其中 48 条在回答同一个问题。
2. **状态只有 5 个词**：`PENDING / PASS / FAIL / ERROR / SKIPPED`（数据库 `CHECK` 已约束）。
   不引入 `INFO`、`WARN` 之类的新词；需要「跑不了」就写 `SKIPPED` 并说明原因，需要「跑挂了」就写 `ERROR`。
3. **v1 不加 `ROW_COUNT` 规则类型。** 行数差异已经由一致性层（golden 的 `rowCount`）覆盖，
   再加一条断言是重复证据。规则类型保持 §5 的 4 种。

写入方（M2）约定：

- `rule_id` 用 `rules.yaml` 里的 `id`，`rule_type` 用 §5 的类型名，`target` 用 `table` 或 `table.column`。
- `actual_value` 存观测值（例如空值率 `{"rate": 0.0123}`），`evidence` 存可复核的最小证据
  （例如 `{"sampleSize": 10228, "violations": 3, "query": "..."}`）。
- 每条规则一次运行只写一行；重跑同一规则覆盖同一行，不追加历史。
- 断言在抽样库上执行时，`evidence` 里必须带 `"scope": "sample"`，前端与报告据此标注 smoke。

对 Gate 的影响：`CRITICAL` 规则的 `FAIL` 直接 `BLOCK`；其余 `FAIL` 只降级为 `WARN` 理由，不阻断。
`SKIPPED` / `ERROR` 的断言不参与判定（Gate 只看 `FAIL`），也不冒充通过——它们只出现在证据页。
断言层暂不自动建单：`assertion_result` 没有 `engine`，硬映射到 `dedup_key` 会猜错归属，
等这条线稳定后复用同一套 `IssueReconciler`。

### 9.8 报告导出（A2，M1）

`GET /api/reports/{runId}?format=json|md`：只导出**一次运行**（`runId`），不跨运行汇总；只支持 JSON 与 Markdown 两种格式。

- `format` 缺省或为空 → `json`；大小写/首尾空白归一化；其它值 → 400 `INVALID_REQUEST`（`details.allowed = ["json","md"]`）。
- 未知运行 → 404 `NOT_FOUND`；未评估 Gate 的运行仍可导出（`gate` 为 `null`，Markdown 写「尚未评估」）。
- 响应头：JSON 为 `application/json;charset=UTF-8`，Markdown 为 `text/markdown;charset=UTF-8`；两者都带
  `Content-Disposition: attachment; filename="datatrust-run-<runId>.<format>"`。
- 每次导出都按当前数据重新渲染，并 upsert `report` 表；每个 `(run_id, format)` 只保留一行快照（`created_at` 更新为本次生成时间）。
- 渲染 SPI：`ReportRenderer`（`format()` + `render(ReportModel)`），当前实现 `JsonReportRenderer` / `MarkdownReportRenderer`。

**JSON 顶层字段**（`schemaVersion = "1.0"`）：

| 字段 | 内容 |
|---|---|
| `schemaVersion` | 固定 `"1.0"` |
| `generatedAt` | 本次导出时间（ISO-8601 字符串） |
| `run` | `id / suiteId / suiteName / status / trigger / contractVersion / sutBuild / sutCommit / totalCases / completedCases / passedCases / failedCases / errorCases / passedImplementations / failedImplementations / errorImplementations / engines / createdAt / startedAt / finishedAt` |
| `gate` | 最近一次 Gate 结论（`runId / decision / score / label / decidedAt / reasons / policy / counts / conformance / reliability`），未评估为 `null` |
| `summary` | `conformancePassed/Total`（实现项级）、`reliabilityPassed/Total`、`evidenceSources {LIVE, RECORDED, SYNTHETIC}`、`issuesTotal`、`blockers`、`warnings` |
| `conformance` | 每条 `test_result` 一行（按 `caseId`、`engine` 排序）：`resultId / caseId / title / engine / status / layer / evidenceSource / rowCount / elapsedMs / goldenVersion / truncated / errorMessage` |
| `reliability` | 每条 `assertion_result` 一行：`id / ruleId / ruleType / target / severity / status / observed / threshold / sampleSize / scope / message / actualValue / evidence` |
| `issues` | 本次运行关联的问题单（`firstSeenRun == runId` 或 `lastSeenRun == runId`）：`id / caseId / engine / severity / status / title / source(manual\|auto) / firstSeenRun / lastSeenRun / createdAt / updatedAt` |
| `notes` | 范围说明：粒度一次运行、数据来源、抽样库 smoke 口径、证据来源如实记录 |

**Markdown 结构**：标题 `DataTrust 验收报告 · 运行 #<id>`；元信息表；`## 1. 结论摘要`（一致性/可靠性通过数与说明、用例计数、证据来源计数、Gate 理由节选前 6 条，其余写「其余 N 条见 JSON 的 `gate.reasons`」）；`## 2. 一致性结果（N 个实现）`（表格 + 执行错误明细）；`## 3. 可靠性断言（N 条，scope = sample）`；`## 4. 本次运行关联的问题单`（最多 12 条，其余写「其余 N 条」）；`## 5. 报告范围说明`。

证据来源如实写 `LIVE / RECORDED / SYNTHETIC`，不把 `RECORDED` 写成 `LIVE`。

