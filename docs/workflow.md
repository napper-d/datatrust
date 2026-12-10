# 协作流程

> Owner：M1 ｜ 更新：2026-12-09

## 1. 分支模型

```text
main                 保护分支，始终可构建、可演示
├─ feat/m1-assembly   平台组装、API、前端、文档
├─ feat/m2-compare    PostgreSQL、比较引擎
├─ feat/m3-orchestration  Hive/fixture、JMS 编排、Docker/CI
└─ feat/m4-lineage    Neo4j、血缘与影响分析
```

- 从 `main` 拉分支，小步提交，频繁合并。
- 每个 PR 尽量 < 400 行；大改拆成契约 + 实现 + 测试。
- 合并前必须 rebase 或 squash，保持线性历史（团队二选一，W1 定）。

## 2. 提交信息

Conventional Commits：

```text
feat(executor): add postgres read-only executor
fix(compare): treat -0.0 as 0.0
test(assertion): cover composite primary key
docs(roles): assign M2 to postgres
chore(ci): cache maven dependencies
```

- 一行摘要 ≤ 72 字符；正文写“为什么”，不写“改了什么”。
- 关联任务：`Refs #12`。

## 3. PR 检查清单

- [ ] 能本地构建：`mvn -f backend/pom.xml verify`
- [ ] 新增/修改逻辑有测试
- [ ] 契约变更已写 RFC 并通知 owner
- [ ] 更新对应模块 README
- [ ] 更新 `docs/ai4se/mN.md`（本阶段 AI 使用记录）
- [ ] 没有提交密码、真实数据、大文件
- [ ] 至少 1 人评审；跨模块需 M1 评审

## 4. 会议节奏

| 会议 | 频率 | 时长 | 产出 |
|---|---|---|---|
| 站会 | 每日 | 15 分钟 | 昨天/今天/阻塞 |
| 集成 | 每周 2 次 | 60 分钟 | 合并到 `main`，跑通检查点 |
| 演示彩排 | 每周 1 次 | 30 分钟 | 按 20 分钟脚本走一遍 |
| 复盘 | 每周五 | 20 分钟 | 下周调整、风险更新 |

站会只回答三个问题，不展开技术讨论；技术讨论会后拉小群。

## 5. Definition of Done

一个任务算完成，必须同时满足：

1. 代码合并到 `main`。
2. 单元测试 + 必要的集成测试通过。
3. 模块 README 更新（行为、配置、限制）。
4. AI4SE 日志记录（prompt、产出、取舍、证据、commit）。
5. 演示路径可走通，或明确标注“未接入演示”。

## 6. AI4SE 工作流

- 每次让 AI 做实质工作前，先写目标与约束。
- 保存：prompt 摘要、AI 产出、接受/修改/拒绝理由、验证命令与结果。
- 证据：文件路径 + commit ID + 必要的命令输出。
- 每人维护 `docs/ai4se/mN.md`；M1 每周汇总到 `docs/ai4se/README.md`。
- 不伪造记录；AI 没参与的决策写“人工决策”。

详细格式见 [`ai4se/README.md`](ai4se/README.md)。

## 7. 任务与标签

| 标签 | 含义 |
|---|---|
| `area:core` | 平台、比较、报告、Gate |
| `area:pg` / `area:hive` / `area:neo4j` | 引擎 |
| `area:ui` | 前端 |
| `area:infra` | Docker、CI、配置 |
| `contract-change` | 契约变更 |
| `blocked` | 等待外部条件 |
| `demo` | 影响演示路径 |

## 8. 发布与提交包

答辩前（W3）：

1. `main` 打 tag `v1.0.0`。
2. 源码与文档分两个文件夹，分别打 ZIP。
3. 报告 PDF、slides PDF、AI4SE 日志一并归档。
4. 按 [`runbook.md`](runbook.md) 的演示清单在干净环境走一遍。

```text
submission/
├─ source/          # datatrust/ 去掉 target、node_modules
├─ docs/            # 报告、slides、AI4SE 汇总
└─ README.txt       # 运行说明、账号、端口
```
