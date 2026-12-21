# 路线图（以“目录发布”为目标节点）

> Owner：M1 ｜ 更新：2026-12-21 ｜ 状态：三个深度块已交付并合入 `main`（PR #2 / PR #3 / `bb83af6`）
> 目标节点：**M1 发布目录 + 任务卡，M2/M3/M4 可以独立开工，不再等 M1。**
>
> 本文只列**跨人协作**与**三个深度块**。M1 自己能在 1–2 天内完成、且只是“给别人铺路”的工作，统一放在第 6 节，**不进入路线图**。

## 1. 分工原则

1. **一人一个深度块**：比较引擎（M2）、异步编排（M3）、血缘影响（M4）。
2. **M1 做组装层**：契约、元数据、导入、断言配置、问题台账、Gate、报告、API、前端、文档。
3. **引擎适配器跟着引擎 owner 走**，不单独成块；适配器是深度块的“入口”，不是全部。
4. **目录唯一 owner**；前端页面另设 **reviewer**，不设第二 owner。
5. 契约先行：`docs/contracts.md` v1.0 冻结后，三人并行。

## 2. 三个深度块

### 2.1 M2 — 一致性比较引擎

**为什么有深度**：整个项目的核心命题是“跨引擎查询结果是否一致”。而“一致”到底怎么定义，全部落在这个引擎里：

- NULL / NaN / Infinity / `-0.0` 怎么算相等；
- 浮点容差是相对还是绝对，`1e-6` 怎么落地；
- 时间戳时区、`timestamp` vs `timestamptz`；
- 数值精度：`numeric(18,2)` vs `double`；
- 行序无关的多重集比较（重复行必须计数）；
- 列顺序、列名大小写；
- 差异要能定位到“哪一行、哪一列、期望值、实际值”；
- 同时做两组比较：**对 golden**（对不对）和**跨引擎**（三者一不一致）。

**交付物**

| 文件 | 内容 |
|---|---|
| `compare/Normalizer.java` | 类型归一化、NULL/浮点/时间规则 |
| `compare/RowHasher.java` | canonical row hash，含列顺序 |
| `compare/ComparisonEngineImpl.java` | 多重集比较、跨引擎比较 |
| `compare/Diff.java` | `missing` / `extra` / `mismatched` |
| `compare/*Test.java` | ≥ 25 个单测，覆盖 8 类边界 |
| `docs/compare.md` | 规则说明 + 为什么这样定义 |

**接口**（见 `contracts.md` §9.1）

```java
public interface ComparisonEngine {
    ComparisonOutcome compare(ComparisonInput input);
}
```

**验收**

```bash
mvn -Dtest='Comparison*Test' test        # 全绿
```

- 1 万行比较 < 1 秒；
- NULL、浮点、`-0.0`、行序、重复行、空结果、列顺序、类型不一致 8 类用例齐全；
- 差异 JSON 能直接渲染到前端差异页。

**依赖**：无（可用 `FakeQueryExecutor` + golden 先开发）。
**人日**：2.5（不含 PG 适配器）。

---

### 2.2 M3 — 异步运行编排

**为什么有深度**：JMS 是本项目 3 个工程亮点之一，而“异步”不是发个消息就完事：

- 运行状态机：`PENDING → RUNNING → SUCCESS / FAILED / CANCELLED`；
- 幂等：同一 `runId` 重复投递只处理一次；
- 部分失败：单条用例 `ERROR` 不能拖垮整个运行；
- 超时与取消：运行中取消要能停；
- 重试与死信：2 次重试后进 DLQ，运行标记 `FAILED`；
- 进度：`GET /api/runs/{id}` 要能返回 `completed/total`；
- 与执行器解耦：通过 `QueryExecutor` 注册表按引擎取实现。

**交付物**

| 文件 | 内容 |
|---|---|
| `suite/RunOrchestrator.java` | 接口（已冻结）；提交、执行、取消 |
| `suite/<实现>.java` | 你要交付的编排器实现（类名自定） |
| `suite/RunProgress.java` | 已存在：进度 DTO |
| `suite/RunState.java` | 已存在：状态枚举 |
| `suite/RunListener.java` | 可选：`@JmsListener` 消费，按需新建 |
| `suite/*Test.java` | 幂等、重试、部分失败、取消 |
| `docs/orchestration.md` | 时序图 + 失败处理 |

> 原计划的 `ExecutorRegistry` 不单独建类：执行器查找已在 `CaseRunner` 里。
> 状态机由 M3 在 `suite/RunStateMachine.java` 落地，非法流转抛 `IllegalRunTransitionException`；见 [tasks/m3.md](tasks/m3.md) §3。

**接口**（见 `contracts.md` §9.2）

```java
public interface RunOrchestrator {
    void submit(long runId);
    void cancel(long runId);
    RunProgress progress(long runId);
}
```

**验收**

```bash
mvn -Dtest='Run*Test' test
```

- 用 `FakeQueryExecutor` 跑 3 条用例，其中 1 条抛异常，运行仍能 `SUCCESS` 且该条为 `ERROR`；
- 同一 runId 投递 3 次，只执行 1 次；
- 取消后 5 秒内状态变 `CANCELLED`；
- DLQ 有消息时 `test_run.status=FAILED`。

**依赖**：M1 的 V1–V5 迁移 + 实体（`test_run` / `test_result`）、`FakeQueryExecutor`。
**人日**：2.5（不含 Hive/Spark）。

---

### 2.3 M4 — 血缘与影响分析

**为什么有深度**：血缘不是画图，而是“回答影响范围”：

- 图模型：`contract / impl / run / diff / finding / gate / table` 七类节点；
- 边：`COVERS / EXECUTES / PRODUCES / RAISES / BLOCKS`；
- 影响分析：给定节点向下游 BFS，处理环、去重、深度限制；
- 覆盖率：17 条契约 × 3 引擎的矩阵，缺哪个实现要能算出来；
- 图结果归一化：Neo4j 返回的节点/关系/路径/嵌套 map → 稳定表格，才能参与比较；
- Mermaid 导出给报告用。

**交付物**

| 文件 | 内容 |
|---|---|
| `lineage/LineageService.java` | 建图、覆盖矩阵、影响分析 |
| `lineage/LineageGraphBuilder.java` | 从运行/差异/发现构建节点与边 |
| `lineage/ImpactAnalyzer.java` | 下游 BFS、环处理 |
| `lineage/MermaidExporter.java` | `lineage.mmd` |
| `executor/neo4j/GraphNormalizer.java` | 图结果 → 表格 |
| `lineage/*Test.java` | 覆盖、影响、环、空图 |
| `docs/lineage.md` | 节点/边定义 + 影响口径 |

**接口**（见 `contracts.md` §9.3）

```java
public interface LineageService {
    CoverageMatrix coverage(long suiteId);
    ImpactResult impact(String nodeKey, int maxDepth);
    String toMermaid(long suiteId);
}
```

**验收**

```bash
mvn -Dtest='Lineage*Test' test
```

- 查 `contract:B05` 返回 3 个实现 + 2 个发现 + Gate 结论；
- 改 `table:product` 能查出受影响的用例数；
- 有环的图不会死循环；
- Mermaid 文本能被 `mmdc` 渲染。

**依赖**：M1 的 V1–V5 迁移 + `lineage_node/edge` 实体；M1 的导入结果。
**人日**：2.5（不含 Neo4j 适配器）。

---

## 3. M1 组装层（薄而宽，不展开）

| 模块 | 内容 | 人日 |
|---|---|---:|
| `catalog` / `suite` | V1–V5 迁移、实体、仓储、套件导入、golden 加载 | 2.5 |
| `assertion` | 4 类规则的通用执行器 + 规则加载（24 条 YAML 由 M2 提供） | 2.0 |
| `issue` | 去重、状态机、流转记录 | 1.5 |
| `gate` | 100% 口径求值 + 原因列表 | 0.5 |
| `report` | 渲染 SPI + Markdown/JSON/JUnit XML | 1.0 |
| `web` | 控制器、DTO、错误模型、OpenAPI | 1.5 |
| `frontend` | 6 页接线、loading/empty/error | 5.0 |
| `docs` / AI4SE | 契约、架构、阶段记录 | 0.5 |
| **合计** | | **≈ 14.5** |

> M1 的工作“数量多、单点浅”，适合由最熟悉全局的人做；三个深度块交给组员，保证每人有可讲的技术点。

## 4. 依赖与关键路径

```text
M1 前置（第 6 节）
   │
   ├─▶ M2 比较引擎 ─────────────┐
   ├─▶ M3 异步编排 ─────────────┤
   └─▶ M4 血缘影响 ─────────────┤
                                 ▼
                         M1 组装 + 前端接线
                                 ▼
                              彩排
```

- 三人之间**没有代码依赖**，只依赖 M1 的契约、迁移、样例数据。
- 唯一串行点是 M1 的“V1–V5 + 实体 + 端口接口”，必须在发布目录前完成。

## 5. 检查点

| 时间 | 检查点 | 通过标准 |
|---|---|---|
| **12-12** | 目录发布 | 三人拿到任务卡，`mvn test` 绿，能独立提交 PR |
| W1 末 | 三个深度块有第一版 | 比较引擎单测绿；编排能跑 Fake；血缘能出 B05 图 |
| W2 中点 | 真实链路打通 | B01 在 PG 上端到端；前端 3 页接真实 API |
| W2 末 | 全量 | 17 条用例、33 个实现可跑；断言/问题/Gate 可用 |
| W3 末 | 彩排 | 6 页无 mock；报告可导出；PDF/slides 完成 |

## 6. 发布目录前必须完成（M1 前置，不列入路线图）

> 2026-12-14 更新：1–12 全部完成。`sample.sqlite → movie_dw_sample` 的装载脚本（`scripts/load_sample_pg.py`）
> 已交付并用 golden 反验；`movie_dw` 全量库只作展示。

| # | 事项 | 产出 | 阻塞谁 | 状态 |
|---|---|---|---|---|
| 1 | Git 初始化 + 首提交 + tag `w1-kickoff` | 仓库 | 全员 | ✅ |
| 2 | V2–V4 迁移（验收模型 / 4 态问题 / 证据来源） | 契约版本、构建号、证据分层、断言表、流转表、报告表、4 态、`evidence_source` | M2/M3/M4 | ✅ |
| 3 | 14 张表的实体 + Repository | `catalog/`、`suite/` 等 | M3/M4 | ✅ |
| 4 | 三个端口接口落成 Java 文件 | `ComparisonEngine`、`RunOrchestrator`、`LineageService` | M2/M3/M4 | ✅ |
| 5 | `contracts.md` v1.0 冻结 | 接口、DTO、golden schema、状态机、血缘 kind | 全员 | ✅ |
| 6 | `suite.yaml` 填满 33 条 implementations | 配置 | M2/M3/M4 | ✅ |
| 7 | 19 个 golden | 真实 bench 数据 | M2 | ✅ |
| 8 | `FakeQueryExecutor` | 测试替身 | M3 | ✅ |
| 9 | 任务卡 `docs/tasks/m2.md`、`m3.md`、`m4.md` | 文档 | 全员 | ✅ |
| 10 | CI 绿：`mvn test` + `npm run build` | `.github/workflows/ci.yml` | 全员 | ✅ 本地通过 |
| 11 | 环境说明 + `movie_dw_sample` 装载 | `runbook.md`、`docker/`、`scripts/load_sample_pg.py` | 全员 | ✅ 已装并反验 |
| 12 | 开工说明：分支、站会、验收命令 | [`kickoff.md`](kickoff.md) | 全员 | ✅ |

> 阻塞已解除：`movie_dw_sample` 已装好，B01/B02/B08/B11 与 golden 逐行一致。M3/M4 也可继续用 `FakeQueryExecutor` 开工；Hive 环境已就绪。

## 7. 未决问题

| # | 问题 | 影响 | 当前默认 | 状态 |
|---|---|---|---|---|
| 1 | 实现数量 | 查询分配与工作量 | 33（B03/B04 只做 Hive） | ✅ 已定 |
| 2 | 问题状态机几态 | DB 与前端不一致 | 4 态：OPEN / FIXING / CLOSED / ACCEPTED | ✅ 已定，V3 + 前端已统一 |
| 3 | Gate 的 WARN 语义 | 100% 口径下是否允许 | 只允许“已接受豁免”用 WARN | 已落 `gate.yaml` |
| 4 | golden 来源 | 是否重新录制 | 从 ETL bench 导入 | ✅ 19 个已导入 |
| 5 | Hive 现场还是 fixture | 演示承诺 | 单机 Spark 3.5.1 已在本机验证；默认 live，离线回放 recorded | ✅ 已定 |
| 6 | 组员认领与每周投入 | 能否按期 | M1–M4 均已认领并交付（M3=董泽福、M4=Scilana） | ✅ 已确认 |

## 8. 相关

- [kickoff.md](kickoff.md) — 开工说明（发给组员的那一条）
- [roles.md](roles.md) — 分工权威版
- [contracts.md](contracts.md) — 接口与 DTO
- [tasks/](tasks/) — 三份任务卡
- [workflow.md](workflow.md) — 分支与 PR
