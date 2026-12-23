# 异步运行编排（M3）

> Owner：M3 ｜ 实现：`suite/JmsRunOrchestrator.java`、`suite/RunStateMachine.java`
> 契约：[contracts.md](contracts.md) §9.2 ｜ 决策：[ADR-0001](decisions/ADR-0001-jms-over-jta.md)
> 状态：已实现并合入 `main`（PR #3，`87ed5d0`）；2026-12-22 三引擎全 `LIVE` 运行 #13 通过（33/33 PASS、24/24 断言 PASS、Gate PASS）。
> 2026-12-23 在最新 `main` 上于 Docker Desktop + Testcontainers PostgreSQL 16 + 嵌入式 ActiveMQ 跑通全量
> **253 tests, 0 failures, 0 errors, 0 skipped**，见本文 §7/§8。

## 1. 一张图看完整链路

```mermaid
sequenceDiagram
    autonumber
    participant UI as POST /api/runs
    participant RS as RunService / RunController
    participant O as JmsRunOrchestrator
    participant Q as quality.run.queue
    participant L as @JmsListener 消费线程
    participant CR as CaseRunner（M1 组装层）
    participant DB as test_run / test_result
    participant AS as AcceptanceService

    UI->>RS: 创建运行（PENDING，totalCases=17）
    RS->>O: submit(runId)
    O->>Q: convertAndSend(runId)
    O-->>RS: 立即返回（HTTP 202）
    Q->>L: 至少一次投递 runId
    L->>DB: claim：PENDING → RUNNING
    loop 每个用例（从 completedCases 之后继续）
        loop 该用例声明的每个实现项（全部用例合计 33 项）
            L->>CR: run(run, suite, queryCase, engine)
            CR->>DB: 组装 → 执行 → 对齐 → 比较 → upsert test_result
            CR-->>L: CaseOutcome（PASS / FAIL / ERROR / SKIPPED）
        end
        L->>DB: completedCases + 1（该用例的全部实现项结束）
    end
    L->>DB: RUNNING → SUCCESS（或重试耗尽 → FAILED）
    L->>AS: onRunFinished(runId)（仅非取消的终态）
    AS->>DB: 先同步问题台账，再判 Gate
```

编排层只做四件事：**认领状态、遍历「用例 × 已声明实现」、更新进度、收尾**。
执行、列对齐、比较、写 `test_result` 全部走 `CaseRunner`；`ResultRecorder` 是
`test_result` 的唯一写入口，编排层没有 `TestResultRepository` 依赖。

## 2. 组件

| 组件 | 职责 |
|---|---|
| `suite/JmsRunOrchestrator` | 实现冻结的 `RunOrchestrator`：`submit` 投递、`cancel` 取消、`progress` 读进度、`@JmsListener` 消费 `quality.run.queue` |
| `suite/RunStateMachine` | 状态机的唯一流转表；非法流转抛 `IllegalRunTransitionException` |
| `common/QueueNames` | `quality.run.queue` / `quality.run.dlq`，生产消费共用 |
| `config/JmsConfig` + `application.yml` | 已 `@EnableJms`；本地默认内嵌 ActiveMQ `vm://`（非持久），`full` profile 走 docker ActiveMQ `tcp://activemq:61616` |
| `gate/AcceptanceService` | 收尾唯一入口：`onRunFinished(runId)`，先同步问题台账、再判 Gate |
| `executor/fixture/FixtureQueryExecutor` | 回放 `packs/movie-dw/fixtures/recorded/{caseId}-hive.json`，证据来源 `RECORDED`；缺失由 `CaseRunner` 记 `SKIPPED` |

## 3. 状态机

```text
PENDING ──▶ RUNNING ──▶ SUCCESS
   │            ├──────▶ FAILED        （重试 2 次仍失败 / 消息处理异常耗尽）
   │            └──────▶ CANCELLED
   ├──▶ CANCELLED                       （排队中取消）
   └──▶ FAILED                          （提交消息失败，由 RunService 兜底标记）
```

- 终态 `SUCCESS / FAILED / CANCELLED` 不能再变。
- 所有状态写入与取消都在 run 级锁内完成，防止取消线程与执行线程互相覆盖。
- 重复 `submit` / 重复消息不会抛异常：已执行或已终态直接忽略（对外表现为幂等）。
- `IllegalRunTransitionException` 只在程序内部尝试非法流转时抛出（有单测覆盖），
  不用于正常的重复投递或对已结束运行 `cancel`（这两个是幂等 no-op）。

## 4. 任务卡里必须处理的 5 个问题

### 4.1 幂等：同一 runId 投递 3 次只执行 1 次

两层保护：

1. **进程内**：`ConcurrentMap<Long, RunHandle> active`。第二条消息进来先拿 run 级锁，
   看到 active 有句柄就直接返回，不会并发重跑。
2. **数据库状态**：终态（以及等待重试时仍为 RUNNING 且 active 有句柄）都让后续消息
   成为 no-op。`submit` 只在 `PENDING` 时向队列发送 runId。

`claim` 仅在 `PENDING` 时写 `RUNNING + startedAt`；遇到「RUNNING 但没有活动句柄」
时按断点恢复（见 §4.3 的 completedCases 续跑），供进程崩溃后 broker 重投时使用。

### 4.2 部分失败：单条 ERROR 不拖垮整体

`CaseRunner.run(...)` 把该实现项的查询失败 / 列不匹配 / 缺比较引擎等全部落成
一条 `ERROR` 的 `test_result`，作为 `CaseOutcome.status` 返回给编排层，不向编排层抛异常。
编排层不因 `ERROR`、`FAIL`、`SKIPPED` 中断循环；所有实现项跑完后运行照常 `SUCCESS`。

> `SUCCESS` 只表示「本次运行的所有实现项都有了一个终态证据」，**不代表 Gate PASS**。
> 验收结论看 `Gate`（由 `AcceptanceService` 在收尾同步与判定）。

### 4.3 重试 2 次后进 DLQ

- 重试对象：**编排单位抛出的异常**（例如加载套件/用例失败、保存进度失败等
  基础设施异常）。`CaseRunner` 正常返回的 `PASS / FAIL / ERROR / SKIPPED` 是数据结论，
  **不重试**，也不把整次运行改成 FAILED。
- 最多 3 次尝试 = 首次 + 重试 2 次（尝试间隔默认 100 ms，配置在常量）。
- 重试从 `test_run.completed_cases` 续跑：已完成整个用例不再重跑；若中断在某个用例的
  中间，该用例从第一个实现项重来，`ResultRecorder` 按
  `(run_id, query_case_id, engine_profile_id)` upsert 同一行，不产生重复证据；
  `completed_cases` 只在用例全部实现项结束后 +1，所以**单调递增**。
- 仍失败：`test_run.status=FAILED`，`summary` 写入
  `{"outcome":"FAILED","reason":"RETRIES_EXHAUSTED","attempts":3,"completedCases":...,"totalCases":...,"error":"..."}`，
  并向 `quality.run.dlq` 发送该 runId（消息体与主队列一致：runId 十进制字符串）。
- `acceptanceService.onRunFinished` 只在成功完成时调用；重试耗尽不判 Gate。

### 4.4 取消：5 秒内 CANCELLED

`cancel(runId)` 在 run 级锁内**立即**把数据库置 `CANCELLED`、写 `finishedAt`、
写摘要（`outcome=CANCELLED, reason=CANCELLED_BY_USER`），因此 `progress()` 在
取消调用返回时就已经看到终态，远小于 5 秒。随后：

- 若存在活动句柄：置 `cancelled=true` 并 `interrupt()` 监听线程；
- 执行循环在每个实现项/用例开始前检查标记，看到取消立即停止；
- 取消线程写 CANCELLED 之后，执行线程的进度写入与 `completeSuccess` 都会在锁内
  再次检查取消标记 / 当前状态，不会把终态改回 SUCCESS/RUNNING；
- 取消的运行**不调用** `acceptanceService.onRunFinished`；
- 对已终态运行再次 `cancel` 是幂等 no-op；对 `PENDING`（消息还在队列里）取消后，
  后续消息 claim 时会因状态是 CANCELLED 直接忽略。

**已知限制（如实记录）**：`QueryExecutor` SPI 没有 cancel 方法，`CaseRunner` 的
`executor.execute()` 是同步阻塞调用。取消时若某个实现项正在 Hive JDBC 里执行，
监听线程会被 interrupt；Hive JDBC 是否立刻响应中断取决于驱动（通常需要
`Statement.cancel()` 才能真正取消）。因此「运行在 5 秒内变成 CANCELLED」能保证；
「已经在飞的那一条查询立刻停止、不再留下它的 test_result」不保证——它返回后编排层
会看到取消标记并停止后续工作，但没有回滚控制。

### 4.5 进度：completed/total 单调递增

- 分母是 `test_run.total_cases`（= 17，QueryCase 数），与 `RunService.create`、
  前端运行页 `completed/cases` 显示一致。
- 分子 `completed_cases` 以「用例」为单位：一个用例声明的所有实现项都返回了
  `CaseOutcome`（PASS/FAIL/ERROR/SKIPPED 都算结束）后才 +1；全部用例合计仍是
  33 个实现级 `test_result`，Gate 按 33 个证据单位校验。
- 进度每次都在 run 级锁内 `find → set → save`；重试从已完成用例之后继续，
  从不重置 `completed_cases`。
- `progress(runId)` 返回 `RunProgress(runId, state, completed, total, updatedAt)`；
  `updatedAt` 取 `finishedAt / startedAt / createdAt` 第一个非空值。

## 5. 证据来源与 fixture 双轨

- live（默认）：`HiveQueryExecutor` 连 `jdbc:hive2://localhost:10000/movie_dw`，返回
  `QueryResult.evidenceSource=LIVE`。
- fixture：`packs/movie-dw/engines/hive.yaml` 的 `demoMode: fixture` 时，
  `HiveQueryExecutor` 把请求委托给 `FixtureQueryExecutor`，只读
  `fixtures/recorded/`，返回 `RECORDED`。**`recorded/` 中的 `source` 必须是 recorded**；
  文件缺失抛 `FixtureMissingException` → `CaseRunner` 记 `SKIPPED`（不是 ERROR）；
  文件损坏 / 来源不对 / `queryHash` 与当前 SQL 不一致（SQL 改了没重录）→ 抛
  `QueryExecutionException` → `ERROR`。
- `queryHash` 口径：SQL 文本 CRLF→LF 后 SHA-256，前缀 `sha256:`。
- 证据来源由 Gate 判定：全部 LIVE 才可能 PASS；出现 RECORDED 最多 WARN；
  SYNTHETIC 直接 BLOCK。`dev/` 目录不参与验收回放。

> fixture 选路注记（P0 后）：`CasePlanner` 不再有 `EngineType` 枚举，`engine_profile.type` 是字符串（`HIVE`）；
> `demoMode` 仍不由 `CasePlanner` 消费，而由 `HiveQueryExecutor` 在内部读 `engineProfile.config.demoMode` 并委托
> `FixtureQueryExecutor`（其 `engineType()=FIXTURE`，不作为第二个 HIVE Bean 注册）。
> `CaseRunner` 按所有 `QueryExecutor.engineType()` 建路由表，不另建 `ExecutorRegistry`。

## 6. 配置与运行

```bash
# 默认：内嵌 ActiveMQ（vm://, 非持久）+ 后端默认配置；本地演示无需额外容器
mvn -f backend/pom.xml spring-boot:run

# 完整 compose：ActiveMQ 用 tcp；DB 等见 docker/README.md
docker compose -f docker/docker-compose.yml --profile full up -d

# 只看编排相关单测
mvn -f backend/pom.xml -Dtest='Run*Test,OrchestratorAutoConfigurationTest' test
```

队列与消息：

| 队列 | 生产者 | 消费者 | 消息体 |
|---|---|---|---|
| `quality.run.queue` | `JmsRunOrchestrator.submit` | `@JmsListener onRunMessage` | runId 字符串（十进制） |
| `quality.run.dlq` | 重试耗尽 / 非法消息 | 人工/运维查看 | runId 字符串；非法消息为原文 |

## 7. 测试

`backend/src/test/java/com/example/datatrust/suite/RunOrchestratorTest.java`（10 个）
与 `OrchestratorAutoConfigurationTest`（2 个）用替身覆盖：

| 必答问题 | 测试方法 |
|---|---|
| 幂等 ×3 | `theSameRunDeliveredThreeTimesIsExecutedOnlyOnce` |
| 部分失败 | `oneCaseErrorDoesNotFailTheWholeRun` |
| 重试 / DLQ | `afterTwoRetriesTheRunIsFailedAndTheRunIdGoesToTheDeadLetterQueue`、`retryResumesFromTheNextCaseAndKeepsCompletedMonotonic` |
| 取消 <5s | `cancellingARunningRunTurnsItCancelledImmediatelyAndCannotBeOverwritten`、`cancellingAPendingRunMakesItsQueuedMessageANoOp` |
| 进度 | `aCaseOnlyCountsAsCompletedAfterAllOfItsImplementationsRan`、`retryResumesFromTheNextCaseAndKeepsCompletedMonotonic` |
| 状态机非法流转 | `stateMachineRejectsIllegalTransitions` |
| 兜底自动失效 | `OrchestratorAutoConfigurationTest.backsOffAsSoonAsAnImplementationBeanExists` |

此外 `JmsRunOrchestratorMessagingTest`（1 个）用**真实的内嵌 ActiveMQ `vm://` + `@EnableJms`**
跑通 `submit → quality.run.queue → @JmsListener → CaseRunner → 收尾`，Repository 用内存替身、
不需要 PostgreSQL；它验证监听器确实被 Spring 接上，而不是只测普通方法调用。

**测试上下文隔离**：测试默认 `spring.jms.listener.auto-startup=false`
（`backend/src/test/resources/application.properties`），`SuiteAndRunApiTest` 用
`@SpringBootTest(properties = "spring.jms.listener.auto-startup=true")` 显式打开。
原因：多个 `@SpringBootTest` 类各自用 Testcontainers 拉 PostgreSQL，却共享同一个进程级
`vm://localhost` broker；前一个测试类的 Spring 上下文仍被缓存、数据库容器已停止时，它残留的
listener 会抢走下一个测试类投到 `quality.run.queue` 的 runId，再连旧 PostgreSQL 失败。
新测试如果也需要真实 JMS 消费，应同样显式打开 listener（或改用独立的 broker 名）。

## 8. 已知限制与未验证项

- 重试与幂等目前是**单实例进程内**模型（`active` 句柄 + DB 状态）。平台未引入集群 /
  分布式锁；`roles.md` 明确不做生产级调度。多实例部署需改为数据库条件更新或锁。
- 内嵌 broker 是非持久内存 broker；应用崩溃会丢失内存中消息。docker `full` profile
  的 ActiveMQ 用 `tcp` 且带卷；持久化/恢复不是本次硬承诺。
- 应用在 RUNNING 中途被杀，重启后如果有 broker 重投，`claim` 会按
  `completed_cases` 断点恢复；这依赖 broker 真的重投，未做专门的崩溃注入测试。
- **真实 PostgreSQL + 嵌入式 ActiveMQ 的 Testcontainers 已验证**：M3 单独交付时（安装 Docker Desktop 4.103.0、
  配置可用的国内 `registry-mirrors` 并拉取 `postgres:16-alpine` 后）全量测试 124 tests 通过；
  2026-12-21 合并 `origin/main`（M2 + M4）后全量 **207 tests, 0 failures, 0 errors, 0 skipped — BUILD SUCCESS**；
  `DataTrustApplicationTests`（1）与 `SuiteAndRunApiTest`（17，真实 `@JmsListener` 异步编排）全部通过。
  本机的 Docker Hub 直连被拒，镜像源是本地 Docker Desktop 配置，不属于仓库内容。
- 2026-12-23 在最新 `main`（含 PR #4/#5、M3 OpenAPI 注解）上再次全量：**253 tests, 0 failures, 0 errors,
  0 skipped — BUILD SUCCESS**；M3 定向测试（Run/OrchestratorAutoConfiguration/Hive/Fixture/ObservationService）全部通过。
- 验收收尾 `onRunFinished` 抛异常时：运行已经 SUCCESS，只记录日志，不重试收尾
  （避免 JMS 重跑已成功运行）。
