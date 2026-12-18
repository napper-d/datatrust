# DataTrust 技术设计（详细版）

> 附录：供实现阶段参考。
> 产品定位、范围与取舍以 `DataTrust-项目设计.md`（提案）为准；本文只保留实现所需信息。
> 版本：1.0 · 2026-12-09

## 1. 范围与原则

- **目标层级：L4（证据层）**，L5 只做轻量支撑。
- **不做**：JTA、RBAC、多租户、AI 功能、复杂图可视化、自定义 SQL 编辑器、生产级调度。
- **核心原则**：通用平台 + 领域 Pack；`bench/` 是协议参考，不是运行时依赖。
- **一条主线**：导入契约 → 异步执行 → 归一化比较 → 证据导出 → Gate。

## 2. 领域模型

| 实体 | 关键字段 | 说明 |
|---|---|---|
| `DataSource` | id, name, type, url, username, encryptedPassword, readOnly, timeoutMs | 被检查的数据源 |
| `Dataset` | id, dataSourceId, name, version, description, owner, tags | 数据集 |
| `DataTable` | id, datasetId, name, schema, rowCount, comment | 表 |
| `DataColumn` | id, tableId, name, dataType, nullable, primaryKey, foreignKey, enumValues, min, max | 字段 |
| `EngineProfile` | id, name, type, version, language, dialect, connectionJson, capabilitiesJson | 引擎/方言/查询语言 |
| `TestSuite` | id, name, version, description, datasetId | 套件 |
| `QueryCase` | id, suiteId, queryId, name, paramsJson, expectedColumnsJson, orderByJson, tolerance, severity, enabled | 查询用例 |
| `QueryImplementation` | id, queryCaseId, engineProfileId, language, body, timeoutMs, maxRows | 某引擎上的实现 |
| `ExpectedResult` | id, queryCaseId, datasetVersion, columnsJson, rowsJson, hash, approvedBy, approvedAt | golden |
| `TestRun` | id, suiteId, datasetVersion, triggerType, status, startedAt, finishedAt, summaryJson | 一次运行 |
| `TestResult` | id, runId, queryCaseId, engineProfileId, status, rowCount, durationMs, resultHash, diffJson, message | 单条结果 |
| `DataAssertion` | id, suiteId, type, target, paramsJson, severity, enabled | 数据断言 |
| `AssertionResult` | id, runId, assertionId, status, observed, expected, failedRows, sampleJson | 断言结果 |
| `Issue` | id, datasetId, testResultId, assertionResultId, title, description, severity, status, assignee, slaDueAt, version | 问题单 |
| `IssueComment` | id, issueId, author, content, createdAt | 评论 |
| `IssueEvent` | id, issueId, type, fromStatus, toStatus, createdAt | 审计 |
| `LineageNode` | id, type, refId, name | 血缘节点 |
| `LineageEdge` | id, fromNodeId, toNodeId, type, transform | 血缘边 |
| `Observation` | id, source, queryId, metric, value, unit, contextJson, observedAt | 性能/观测数据 |

## 3. 测试模型

### 3.1 测试类型

| 类型 | 对象 | 判定 | 例子 |
|---|---|---|---|
| `DATA_ASSERTION` | 表/字段 | 规则通过/失败 | PK、FK、空值率、值域 |
| `QUERY_CONFORMANCE` | 查询实现 | 与 golden 或其他引擎一致 | B02 三库结果哈希一致 |
| `RESULT_CONTRACT` | 查询输出 | 列名/类型/排序/行数符合契约 | B02 必须返回 `year, review_count, avg_rating` |
| `PERFORMANCE_BUDGET` | 查询实现 | 耗时阈值或回归阈值 | B02 median < 2s，或比上版慢不超过 20% |

`TestCase` 是抽象概念：查询类用例落为 `QueryCase`，数据类用例落为 `DataAssertion`。

### 3.2 状态与严重级别

- 状态：`PENDING`、`RUNNING`、`PASS`、`FAIL`、`ERROR`、`SKIPPED`。
- 严重级别：`CRITICAL`、`HIGH`、`MEDIUM`、`LOW`。
- `TestRun` 一旦开始，结果 append-only，不覆盖历史。

### 3.3 套件与运行

```text
TestSuite 1 ── * QueryCase 1 ── * QueryImplementation
     │
     └── * DataAssertion

TestRun 1 ── * TestResult
     └── * AssertionResult
```

## 4. 执行层

### 4.1 SPI

```java
public interface QueryExecutor {
    String engineType();
    String language();                 // SQL / CYPHER
    QueryResult execute(QueryRequest request);
}
```

```java
public record QueryRequest(
    Long queryCaseId,
    String body,
    Map<String, Object> params,
    int timeoutMs,
    int maxRows
) {}

public record QueryResult(
    List<String> columns,
    List<Map<String, Object>> rows,
    int rowCount,
    long durationMs,
    List<String> warnings
) {}
```

### 4.2 实现

| 实现 | 说明 |
|---|---|
| `JdbcQueryExecutor` | PostgreSQL、SQLite、Hive/Spark（JDBC） |
| `Neo4jQueryExecutor` | Cypher，Bolt/HTTP |
| `FixtureQueryExecutor` | 回放已记录结果，用于 CI 或无环境演示 |

### 4.3 安全与限制

- 只读连接；支持时执行 `SET TRANSACTION READ ONLY`。
- 查询超时、最大返回行数、最大结果字节数。
- 参数化；表名/列名从元数据白名单取，禁止拼接用户输入。
- 禁止 DDL/DML；`CUSTOM_SQL` 默认禁用。

## 5. 归一化与比较

### 5.1 归一化步骤

```text
原始结果
 → 列映射（alias → canonical name）
 → 类型归一（数值/时间/布尔/字符串）
 → NULL 统一（null / "NULL" / "" / "\\N"）
 → 浮点精度（默认 6 位）
 → NaN / Infinity / -0.0
 → 排序键（默认行序无关）
 → 可选去重
 → canonical JSON → SHA-256
```

### 5.2 比较模式

| 模式 | 说明 |
|---|---|
| `EXACT` | 完全一致 |
| `TOLERANT` | 浮点容差，默认 `1e-6` |
| `SUBSET` | 期望结果是实际结果的子集 |
| `SCHEMA_ONLY` | 只校验列名/类型 |
| `CUSTOM` | 自定义比较器 |

### 5.3 算法

- 对左右结果分别构建 `Map<RowHash, Integer>` 计数。
- 差异 = 计数差；复杂度 O(n)，优于逐行扫描的 O(n×m)。
- 输出：缺失行、多余行、列级差异、样例（默认 5 条）。
- 大结果集支持 `HASH_ONLY` 模式，只比哈希，不保留全量行。

### 5.4 差异示例

```json
{
  "equal": false,
  "leftRows": 1200,
  "rightRows": 1179,
  "missingFromRight": 21,
  "extraInRight": 0,
  "samples": [
    {"year": 2019, "review_count": 4521, "avg_rating": 4.21}
  ],
  "message": "右侧缺少 21 行"
}
```

## 6. 数据断言

### 6.1 规则类型

| 类型 | 作用域 | 参数 | 说明 |
|---|---|---|---|
| `ROW_COUNT` | TABLE | expected, min, max, tolerance | 行数 |
| `UNIQUENESS` | TABLE | columns | 单列/复合主键唯一 |
| `NOT_NULL` | COLUMN | column | 非空 |
| `NULL_RATE` | COLUMN | column, maxRate | 空值率 |
| `RANGE` | COLUMN | column, min, max, inclusive | 值域 |
| `ENUM` | COLUMN | column, allowedValues | 枚举 |
| `REGEX` | COLUMN | column, pattern | 正则 |
| `REFERENTIAL_INTEGRITY` | RELATION | columns, references | 外键孤儿 |
| `FRESHNESS` | COLUMN | column, maxAge | 新鲜度 |
| `DUPLICATE_RATE` | TABLE | columns, maxRate | 重复率 |
| `CUSTOM_SQL` | TABLE | sql, maxRows | 只读 SQL（默认禁用） |

### 6.2 24 项检查映射

| 检查组 | 数量 | 规则类型 | 说明 |
|---|---:|---|---|
| 主键唯一 | 10 | `UNIQUENESS` | `columns` 单列或复合 |
| 外键孤儿 | 7 | `REFERENTIAL_INTEGRITY` | `columns` + `references` |
| 空值率 | 4 | `NULL_RATE` | `review.rating`、`review.review_date`、`product.v8_class`、`entity.year` |
| 值域/枚举 | 3 | `RANGE` / `ENUM` | `rating_range`、`v8_class_enum`、`role_enum` |

> 具体 `id` 以 ETL 项目 `docs/05_数据治理.md` 为准；Java 侧不硬编码，全部来自 Rule Pack。

### 6.3 复合主键与安全

```yaml
- id: PK_product_genre
  type: UNIQUENESS
  scope: TABLE
  target: product_genre
  params:
    columns: [asin, genre_id, source]
  severity: CRITICAL
```

```sql
SELECT COUNT(*) - COUNT(DISTINCT (asin, genre_id, source)) FROM product_genre;
```

- 表名/列名必须存在于元数据白名单。
- 标识符按方言引用；值一律参数化。
- 只读连接、超时、行数上限。

## 7. 报告与治理产物

### 7.1 产物清单

| 文件 | 内容 | 读取方 |
|---|---|---|
| `run_manifest.json` | 数据版本、引擎版本、时间、git commit、机器 | 审计 |
| `quality_report.json` | 与 ETL 项目兼容的质量报告 | 数仓报告 |
| `counts.json` | 10 张表行数 | `validate_counts.py` |
| `query_results/<engine>/<query_id>.json` | 单查询结果与哈希 | 回归 |
| `comparison_summary.csv` | 查询 × 引擎 × 状态 × 耗时 | 报告/图表 |
| `issues/ISS-*.md` | 问题台账 | 治理 |
| `lineage/lineage.mmd` | Mermaid 血缘 | 报告 |
| `junit.xml` | CI 结果 | GitHub Actions |

### 7.2 `quality_report.json` 关键字段

```json
{
  "engine": "postgres",
  "dataset_version": "20261202",
  "dataset_scope": "sample",
  "tables": {
    "review": {"rows": 1916021, "expected": 1916021, "status": "pass"}
  },
  "checks": [
    {"id": "PK_review_review_id", "type": "uniqueness", "status": "pass", "failed_rows": 0}
  ],
  "summary": {"total": 24, "passed": 24, "failed": 0}
}
```

### 7.3 Gate

| 条件 | 结果 | CLI 退出码 |
|---|---|---:|
| 全部契约用例通过，无未接受发现 | `PASS` | 0 |
| 全部用例通过，但存在已接受的告警/豁免 | `WARN` | 0 |
| 任一契约用例失败（未被豁免） | `BLOCK` | 1 |
| 执行错误 | `ERROR` | 3 |

> 查询验收目标是 **100% 契约用例通过**。`WARN` 不允许掩盖失败，只用于记录已接受（`ACCEPTED`）的告警或显式豁免；任一未豁免失败直接 `BLOCK`。

```bash
java -jar datatrust.jar gate --suite movie-dw --engine postgres --fail-on CRITICAL
```

## 8. 问题台账与血缘

### 8.1 状态机

```text
OPEN → TRIAGED → IN_PROGRESS → RESOLVED → CLOSED
  ↑                                      │
  └────────────── REOPENED ←─────────────┘
```

- 去重键：`(suiteId, testCaseId, engineId, datasetVersion)`。
- 每次流转写 `IssueEvent`。
- 导出 Markdown 对齐 ETL 模板：

```markdown
| 编号 | 发现时间 | 现象 | 影响范围 | 原因 | 处理 | 状态 |
|---|---|---|---|---|---|---|
| ISS-001 | 2026-12-20 | B02 在 Hive 缺少 21 行 | B02、年度趋势图 | 待查 | 待处理 | OPEN |
```

### 8.2 血缘与影响

- 节点：`DATASET`、`TABLE`、`COLUMN`、`QUERY`、`RESULT`、`REPORT`、`ISSUE`。
- 边：`DERIVES_FROM`、`READS`、`WRITES`、`REFERENCES`、`IMPACTS`。
- 影响分析：邻接表 + 递归 CTE 或 BFS。

```sql
WITH RECURSIVE downstream AS (
  SELECT to_node_id AS node_id FROM lineage_edge WHERE from_node_id = :nodeId
  UNION ALL
  SELECT e.to_node_id FROM lineage_edge e
  JOIN downstream d ON e.from_node_id = d.node_id
)
SELECT * FROM downstream;
```

## 9. API 草案

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/engines` | 新增引擎 |
| POST | `/api/engines/{id}/test` | 测试连接 |
| POST | `/api/datasets/import` | 导入 dataset |
| GET | `/api/datasets/{id}/schema` | 表/字段 |
| POST | `/api/suites/import` | 导入套件 |
| GET | `/api/suites` | 套件列表 |
| POST | `/api/runs` | 触发运行 |
| GET | `/api/runs/{id}` | 运行状态 |
| GET | `/api/runs/{id}/results` | 结果 |
| GET | `/api/runs/{id}/diff` | 差异 |
| GET | `/api/reports/{runId}` | 导出报告 |
| GET | `/api/issues` | 问题列表 |
| PATCH | `/api/issues/{id}` | 状态流转 |
| GET | `/api/lineage/{nodeId}/impact` | 影响分析 |
| POST | `/api/gates/evaluate` | Gate 评估 |
| POST | `/api/observations/import` | 导入性能数据 |
| GET | `/api/compare` | 质量/性能对比 |

## 10. 包结构

```text
com.example.datatrust
├─ catalog/       DataSource, Dataset, DataTable, DataColumn
├─ suite/         TestSuite, QueryCase, TestRun, TestResult
├─ executor/      QueryExecutor, Jdbc, Neo4j, Fixture
├─ compare/       Normalizer, Comparator, Diff
├─ assertion/     RuleType, Evaluator, Registry
├─ report/        Renderer, Gate, Exporter
├─ issue/         Issue, StateMachine, Exporter
├─ lineage/       Node, Edge, Impact
├─ observation/   Benchmark import
├─ web/           Controllers, DTOs, ErrorHandler
├─ config/        JmsConfig, OpenApiConfig, JacksonConfig
└─ common/        Crypto, PageResponse, ApiError
```

## 11. 配置示例

### 11.1 `engine.yaml`

```yaml
engine:
  name: postgres
  type: POSTGRES
  language: SQL
  dialect: postgres
  url: jdbc:postgresql://localhost:5432/movie_dw
  readOnly: true
  timeoutMs: 60000
```

### 11.2 `suite.yaml`

```yaml
suite:
  id: movie-dw
  dataset: movie_dw
  version: "20261202"
  cases:
    - queryId: B02
      severity: HIGH
      tolerance: 1e-6
      expectedColumns: [year, review_count, avg_rating]
      implementations:
        - engine: postgres
          body: |
            SELECT ...
        - engine: neo4j
          language: CYPHER
          body: |
            MATCH ...
```

### 11.3 `rules.yaml`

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

  - id: null_entity_year
    type: NULL_RATE
    target: entity.year
    params: { maxRate: 0.65 }
    severity: MEDIUM
```

## 12. 测试策略

| 层级 | 范围 | 工具 |
|---|---|---|
| 单元 | Normalizer、Comparator、Evaluator、Gate | JUnit 5、Mockito |
| 集成 | Repository、Executor、JMS | `@DataJpaTest`、Testcontainers、embedded ActiveMQ |
| 契约 | suite/rules/report schema | JSON Schema |
| E2E | 导入 → 运行 → 差异 → 问题 → 导出 → Gate | `@SpringBootTest` + MockMvc |
| 交叉验证 | Java vs Python bench | 同一 golden，比较哈希 |

## 13. 3 周排期

| 周 | 日 | 任务 |
|---|---|---|
| 1 | D1–D2 | 骨架、实体、Flyway、引擎 CRUD、PG executor |
| 1 | D3–D4 | 套件导入、golden 加载、基础归一化 |
| 1 | D5 | 比较器 + 差异 + B01 端到端 |
| 2 | D6–D7 | Neo4j / fixture executor、引擎配置 |
| 2 | D8–D9 | 24 项断言、Rule Pack、白名单 |
| 2 | D10 | JMS 异步、重试、死信、运行状态 |
| 3 | D11–D12 | 报告、Gate、JUnit XML、问题台账 |
| 3 | D13 | 血缘/影响、UI 页面 |
| 3 | D14 | 测试、Docker、CI、文档、彩排 |

## 14. 复用边界

### 14.1 复用

- 数据：`data/sample.sqlite` 或更小子集。
- 契约：`bench/catalog/queries.yaml`、`docs/02`。
- 标准答案：`bench/catalog/golden/*.json`。
- 规则：`docs/05` 的 24 项检查。
- 版本：`data/manifest.json`。
- 性能：`bench/results/*/summary.csv`。
- 概念：归一化、哈希、golden、基准协议。

### 14.2 不复用

- 不复制 Python 代码。
- 不在运行时调用 ETL 项目脚本。
- 不重复提交同一份报告/PPT。
- 不把 ETL 项目的结论当作本项目结论。

### 14.3 `REUSE.md` 模板

```markdown
# Reuse Statement

## Reused
- Query contracts: bench/catalog/queries.yaml (commit ...)
- Golden: bench/catalog/golden/*.json (commit ...)
- Quality rules: docs/05 (commit ...)
- Data: sample.sqlite (version ...)

## Not reused
- Python runner/compare code
- Runtime dependency on the ETL repository
- Report/PPT text

## Boundary
Java platform independently executes and compares; the ETL bench is a
reference implementation and cross-validation baseline.
```

### 14.4 交叉验证

- 同一 golden、同一查询、同一引擎，Java 与 Python 各跑一次。
- 哈希一致：信心；不一致：记录差异、定位原因。
- 差异本身就是治理证据，不是失败。

## 15. 运行流程

```text
POST /api/runs
  → 创建 TestRun(PENDING)，提交事务
  → JmsTemplate.send("quality.run.queue", {runId})
  → @JmsListener 消费，置 RUNNING
  → 逐条执行 QueryCase × EngineProfile
  → 执行 DataAssertion
  → 写 TestResult / AssertionResult
  → 归一化 + 比较 + 差异
  → 生成报告 / 问题单 / 血缘
  → Gate 评估
  → 更新 TestRun(SUCCESS/FAILED)
  → UI 轮询或 SSE 展示
```

- 失败重试；超过次数进 DLQ。
- `runId` 唯一约束保证幂等。
- 结果 append-only，不覆盖历史。

## 16. 与 ETL 项目的对应关系

| ETL 项目产物 | DataTrust 用法 | DataTrust 产物 | ETL 项目用法 |
|---|---|---|---|
| `bench/catalog/queries.yaml` | 导入为 QueryCase | `comparison_summary.csv` | 报告/图表 |
| `bench/catalog/golden/*.json` | 导入为 ExpectedResult | `quality_report.json` | 治理章节 |
| `docs/05` 的 24 项检查 | 导入为 Rule Pack | `issues/ISS-*.md` | `governance/issues/` |
| `data/manifest.json` | 数据集版本/行数基线 | `lineage/lineage.mmd` | `governance/lineage/` |
| `bench/results/*/summary.csv` | 性能基线 | `junit.xml` | CI |
| `warehouse/*/quality/*.json` | 对比基线 | `run_manifest.json` | 审计/复现 |

**边界**：DataTrust 读取这些文件作为输入，但不修改 ETL 仓库；导出到独立目录，由 ETL 项目决定是否回填。

## 17. 风险与对策

| 风险 | 对策 |
|---|---|
| Hive 环境重 | 适配器 + fixture 回放；现场只承诺 PG/Neo4j |
| 三引擎结果对不上 | 每个查询配置归一化规则；差异写进报告，不强行判错 |
| 范围膨胀 | 以提案“明确不做”为准；新需求进 backlog |
| 被看成 bench 重写 | 强调持久化/工作流/Gate/UI/API；交叉验证 |
| 学术复用 | `REUSE.md` + commit 证据；两门课报告不同 |
| 时间不足 | 先保 PG + golden + 报告 + Gate；Neo4j/Hive 可降级 |
