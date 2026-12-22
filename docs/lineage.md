# 血缘与影响分析

M4 · 2026-12-17 · [接口约定](contracts.md#93-lineageservicem4)

## 如何查询

先导入套件。查询血缘不要求 Neo4j 在线，使用的是平台 PostgreSQL 中已产生的验收证据。

```powershell
Invoke-RestMethod -Method Post 'http://localhost:8080/api/suites/import?packId=movie-dw'
Invoke-RestMethod 'http://localhost:8080/api/lineage/contract:B05/impact'
Invoke-RestMethod 'http://localhost:8080/api/lineage/table:product/impact?maxDepth=1'
```

- `coverage(suiteId)` 返回 17 行 × 3 列（引擎列由套件 `implementations` 动态提取，不写死引擎名）。33 格有实现声明，尚无结果时显示 PENDING。18 格无声明，显示 MISSING。声明与文件是否就绪分开判断，文件见 `GET /api/packs`。
- `impact(nodeKey, maxDepth)` 只沿下游遍历。表、契约、实现取创建时间最近的套件，同一时间取较大 ID。指定执行、差异或发现时按实际结果 ID 定位历史证据。空库、未知节点返回空集合。根节点由 root 单独表示。
- `toMermaid(suiteId)` 输出 flowchart LR 文本；HTTP 端点为 `GET /api/lineage/mermaid/{suiteId}`（`text/plain`），覆盖页“导出 Mermaid”按钮直接复制该文本。

## 证据如何关联

[LineageServiceImpl](../backend/src/main/java/com/example/datatrust/lineage/LineageServiceImpl.java) 在只读、可重复读事务中构建临时图。按契约与引擎分别取有结果的最新运行，按该运行取最后一次 Gate。避免读取大列 actual 和 diff。无需定期同步 lineage_node 和 lineage_edge，也没有第二份需清理的证据。

| 节点示例 | 来源与下游 |
|---|---|
| `table:product` | 逻辑输入表来自各用例 `suite.yaml` 的 `tables`（P0 起不再有 `MovieTables` 硬编码）；COVERS 指向读取该表的契约（例如 B02、B03、B04、B13）。按表维护，不解析字段级血缘。 |
| `contract:B05` | 由 query_case 导入快照生成，COVERS 指向声明的三个实现。 |
| `impl:B05:neo4j` | 文件、最近状态来自声明和结果，EXECUTES 指向一次执行。 |
| `run:7:42` | 表示运行 7 的结果 42。用结果 ID 隔离同批其他用例，PRODUCES 指向差异和运行级 Gate。 |
| `diff:42` | FAIL 或 ERROR 会生成节点，status 区分比较失败和执行异常。RAISES 指向 result_id 匹配的发现。 |
| `finding:9` | metadata 保留来源、运行和结果 ID，便于反查。人工登记必须能通过 run_id 确定套件，并按契约或具体实现挂接。 |
| `gate:12` | 结论读取 gate_result。仅当判定为 BLOCK 且 BLOCKER 理由明确引用该 resultId 时才连 BLOCKS，未关联问题则从差异直连。 |

[LineageGraph](../backend/src/main/java/com/example/datatrust/lineage/LineageGraph.java) 用队列执行 BFS，入队时标记节点，保留汇合边和环边。默认深度 6，0 表示不展开。仅当深度边界外还有未访问节点时设置 truncated。遍历时间与访问的节点和边数之和成正比。

## 从发现反查来源

对自动登记的问题，先读问题详情，再按返回的两个 ID 定位执行和差异。下例假设问题编号为 9。

```powershell
$api = 'http://localhost:8080/api'
$issue = Invoke-RestMethod "$api/issues/9"
$run = $issue.detail.runId
$result = $issue.detail.resultId
Invoke-RestMethod "$api/lineage/run:${run}:$result/impact"
Invoke-RestMethod "$api/lineage/diff:$result/impact"
Invoke-RestMethod "$api/lineage/finding:9/impact"
Invoke-RestMethod "$api/gates/$run"
```

复测通过会更新 lastSeenRun 并关闭自动问题，detail.runId 与 detail.resultId 仍指向最后一次失败。再次失败时同一问题会指向新的失败结果。finding 的下游只含它实际阻断的 Gate。手工登记没有 resultId，不推断差异或阻断关系。

## 验证与前端衔接

```powershell
mvn -f backend/pom.xml "-Dtest=Lineage*Test" test
mmdc -i backend/target/lineage-test.mmd -o backend/target/lineage-test.svg
```

集成测试使用独立 PostgreSQL 容器和真实套件，构造同批 B01、B05 结果，调用 AcceptanceService 建单和判定。B05 应返回 3 个实现、2 个自动发现、1 个 Gate，B01 的问题不能混入。该示例图只用于测试。

覆盖页已接入（M1，A3）：

- 覆盖矩阵直接读 `GET /api/lineage/coverage/{suiteId}`：区分未声明（`covered=false`）、未执行（`PENDING`，有实现但尚无结果）、已跳过（`SKIPPED`）与最近结果状态；`App.jsx` 不再按 `caseId` 汇总问题来推导证据链。
- 证据链按选中契约调用 `GET /api/lineage/{nodeKey}/impact`，节点与边由后端按 `resultId` 组装；发现分为“自动登记（按 result_id 关联）”与“人工登记（无 result_id）”两组展示；选中节点后再次调用 `impact` 展示其下游影响。
- Gate 是运行级结论：侧栏按 `BLOCKS` 边列出阻断来源，并说明 `BLOCK` 也可能来自覆盖不完整或其他契约，不再用当前契约的发现数量解释所有阻断。
- “导出 Mermaid”复制 `GET /api/lineage/mermaid/{suiteId}` 的真实文本。
