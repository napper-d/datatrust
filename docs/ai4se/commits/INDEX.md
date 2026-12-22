# 被引用 commit 的 `git show` 存档

> 由 `scripts/export_ai4se_commits.py` 生成，请勿手改；交付前重新运行即可刷新。
> 覆盖范围：`HEAD` 可达的全部 74 个 commit（截至生成时）。
> 每个文件是对应 commit 的完整 `git show --format=fuller --stat --patch` 输出；
> 合并提交使用 `-m --first-parent`，展示相对第一父提交带进来的改动。

| Commit | 日期 | 主题 | 被引用于 |
|---|---|---|---|
| [`07659b7`](07659b7.txt) | 2026-12-10 | chore: initial scaffold for DataTrust acceptance platform | m1.md、phase-1-scaffold.md、stages.md |
| [`ecab12b`](ecab12b.txt) | 2026-12-10 | feat(pack): import real bench golden, align suite with 17 contracts, add kickoff | m1.md、stages.md |
| [`291be2d`](291be2d.txt) | 2026-12-10 | docs: align query counts, gate policy v1.0, add scripts README | m1.md、stages.md |
| [`1dcdef3`](1dcdef3.txt) | 2026-12-10 | docs: refresh README status for w1-kickoff | — |
| [`0611d79`](0611d79.txt) | 2026-12-10 | docs(ai4se): record W1 kickoff work and fix stale frontend owner | — |
| [`3d4811e`](3d4811e.txt) | 2026-12-10 | refactor(scope): follow ETL contract with 33 implementations | stages.md |
| [`2f59031`](2f59031.txt) | 2026-12-10 | feat(issue): collapse lifecycle to 4 states | stages.md |
| [`78b62ea`](78b62ea.txt) | 2026-12-11 | feat(evidence): track evidence source per test result | stages.md |
| [`6f373fe`](6f373fe.txt) | 2026-12-11 | docs: clarify golden vs actual, and single-node Hive sufficiency | stages.md |
| [`067f906`](067f906.txt) | 2026-12-11 | feat(docker): add single-node Spark for Hive, drop synthetic fixtures | stages.md |
| [`daa346d`](daa346d.txt) | 2026-12-11 | docs: align release docs with V1-V4 and live Hive | — |
| [`788845b`](788845b.txt) | 2026-12-11 | docs(contracts): document gate score and fixture sources | — |
| [`249ec03`](249ec03.txt) | 2026-12-11 | docs: align kickoff date and M2 AI4SE ownership | — |
| [`e1ba32a`](e1ba32a.txt) | 2026-12-11 | docs(frontend): mark mock numbers as demo-only | — |
| [`8eefe69`](8eefe69.txt) | 2026-12-11 | feat(api): import suite.yaml, run API, issue ledger, unified errors | stages.md |
| [`ce1f148`](ce1f148.txt) | 2026-12-11 | feat(gate): evaluate acceptance gate and sync the issue ledger | stages.md |
| [`599792a`](599792a.txt) | 2026-12-11 | feat(web): wire the console to the real API | stages.md |
| [`466482f`](466482f.txt) | 2026-12-11 | feat(issues): let people log findings by hand | stages.md |
| [`93f791f`](93f791f.txt) | 2026-12-14 | feat(contract): carry evidence source on results and register engines from the pack | m1.md、stages.md |
| [`21e3630`](21e3630.txt) | 2026-12-14 | feat(suite): add the single-case execution path from plan to evidence | m1.md、stages.md |
| [`65fcf72`](65fcf72.txt) | 2026-12-14 | feat(diff): show golden and engine rows side by side per case | m1.md、stages.md |
| [`4f649ef`](4f649ef.txt) | 2026-12-14 | docs: pin down the assertion contract and record the seam work | — |
| [`b71878b`](b71878b.txt) | 2026-12-14 | docs(contract): bump to v1.1 and list the additive changes | stages.md |
| [`30bf253`](30bf253.txt) | 2026-12-14 | fix(ui): stop the run status from impersonating the gate verdict | stages.md |
| [`9f5a710`](9f5a710.txt) | 2026-12-14 | feat(pack): show where contract files go and what is still missing | stages.md |
| [`61bb255`](61bb255.txt) | 2026-12-14 | docs: align the task cards with the code before the team starts | stages.md |
| [`b98d3da`](b98d3da.txt) | 2026-12-14 | feat(data): build the acceptance database the golden files were made from | stages.md |
| [`395becf`](395becf.txt) | 2026-12-14 | docs(runbook): say plainly that the delivery package is the full dataset, not the sample | — |
| [`73b616b`](73b616b.txt) | 2026-12-14 | docs(runbook): note that sample.sqlite is a generated file, absent after a fresh clone | m3.md、m4.md |
| [`a2ae025`](a2ae025.txt) | 2026-12-17 | 完成归一化和行哈希 | m2.md、stages.md |
| [`feb8e5b`](feb8e5b.txt) | 2026-12-17 | fix(suite): retain null filters in movie golden parameters | m4.md、stages.md |
| [`0b4d09c`](0b4d09c.txt) | 2026-12-17 | feat(neo4j): run read-only Cypher and normalize graph cells | m4.md、stages.md |
| [`22cc724`](22cc724.txt) | 2026-12-17 | feat(pack): implement the twelve movie queries for Neo4j | m4.md、stages.md |
| [`1271a8d`](1271a8d.txt) | 2026-12-17 | test(neo4j): verify imported suite plans against sample goldens | m4.md、stages.md |
| [`19262bc`](19262bc.txt) | 2026-12-17 | 完成比较引擎，实现哈希匹配、浮点容差增广路匹配、字段级差异分析及Golden验证测试 | m2.md、stages.md |
| [`27b21fb`](27b21fb.txt) | 2026-12-17 | feat(lineage): trace downstream impact and historical gate evidence | m4.md、stages.md |
| [`e5c2b47`](e5c2b47.txt) | 2026-12-17 | docs(m4): record acceptance checks and review notes | stages.md |
| [`c5ef506`](c5ef506.txt) | 2026-12-17 | 完成PostgreSQL查询执行器、数据库连接管理与Schema元数据探查，补充单元测试及集成测试 | m2.md、stages.md |
| [`5f04ede`](5f04ede.txt) | 2026-12-17 | 完成11条PostgreSQL基准查询，补充Golden一致性验证、API测试及相关文档 | m2.md、stages.md |
| [`be001d1`](be001d1.txt) | 2026-12-17 | 完成24项PostgreSQL数据质量规则配置，补充规则校验、抽样库验收测试及相关文档 | m2.md、stages.md |
| [`0bbd99e`](0bbd99e.txt) | 2026-12-17 | 完成比较引擎索引优化与B09查询性能优化，补充性能基准测试、Python Bench交叉验证及测试证据归档 | m2.md、stages.md |
| [`7cb4345`](7cb4345.txt) | 2026-12-17 | 完善一致性比较引擎文档，补充差异定位说明、PostgreSQL索引优化建议 | m2.md、stages.md |
| [`b2443b0`](b2443b0.txt) | 2026-12-17 | AI4SE | stages.md |
| [`e44f638`](e44f638.txt) | 2026-12-18 | Merge pull request #2 from napper-d/feat/M2 | stages.md |
| [`bb83af6`](bb83af6.txt) | 2026-12-18 | Merge remote-tracking branch 'origin/feat/m4-lineage' | m3.md、stages.md |
| [`1196435`](1196435.txt) | 2026-12-18 | docs(ai4se): add five-stage index, inputs archive, and git show exports | m3.md |
| [`2a11fd6`](2a11fd6.txt) | 2026-12-21 | feat(m3): 完成 JMS 异步编排、Hive 执行器与 fixture 回放 | m3.md、stages.md |
| [`d7c6bc4`](d7c6bc4.txt) | 2026-12-21 | Merge remote-tracking branch 'origin/main' into feat/m3-orchestration | m3.md、stages.md |
| [`87ed5d0`](87ed5d0.txt) | 2026-12-21 | Merge pull request #3 from napper-d/feat/m3-orchestration | m3.md、stages.md |
| [`e707b60`](e707b60.txt) | 2026-12-21 | docs: sync status and AI4SE records after merging M3 (PR #3) | — |
| [`b440752`](b440752.txt) | 2026-12-21 | fix(backend): 关闭 JSP Servlet 自动注册，修复 hive-jdbc 导致的嵌入式 Tomcat 启动失败 | stages.md |
| [`f50a708`](f50a708.txt) | 2026-12-21 | feat(assertion): 实现 24 条可靠性断言的通用执行器并接入运行收尾 | stages.md |
| [`7555bd3`](7555bd3.txt) | 2026-12-21 | feat(lineage): 覆盖与影响页接入真实 /api/lineage 接口 | stages.md |
| [`b450f42`](b450f42.txt) | 2026-12-21 | docs: 同步 A1 断言执行器与 A3 覆盖页接入后的仓库状态 | — |
| [`bd36671`](bd36671.txt) | 2026-12-21 | docs(ai4se): 重跑 commit 存档（补入 A1/A3/文档同步等新提交） | — |
| [`a24f34b`](a24f34b.txt) | 2026-12-22 | fix(demo): 统一 compose 管理三引擎抽样环境并补齐一键 bootstrap | stages.md |
| [`dc840f2`](dc840f2.txt) | 2026-12-22 | feat(p0): 引擎配置化与通用 JDBC 执行器 | m1.md、stages.md |
| [`ac05d89`](ac05d89.txt) | 2026-12-22 | feat(p0): tables 进入 suite.yaml，新增通用 pack 校验与模板 | m1.md、stages.md |
| [`1efad3c`](1efad3c.txt) | 2026-12-22 | feat(p0): 通用数据 loader、bootstrap.yaml 与统一装载入口 | m1.md、stages.md |
| [`bb75b15`](bb75b15.txt) | 2026-12-22 | feat(p0): 页面一键装载（bootstrap 接口、原生目录选择与前端装载区） | m1.md、stages.md |
| [`fc60b28`](fc60b28.txt) | 2026-12-22 | docs(p0): 扩展指南、文档同步与 P0 收尾验证 | — |
| [`29b8fbf`](29b8fbf.txt) | 2026-12-22 | docs(ai4se): 重新生成 commit 存档（补入环境修复与 P0 提交） | — |
| [`b8a7aaa`](b8a7aaa.txt) | 2026-12-22 | fix(overview): separate implementation and case pass counts | m1.md、stages.md |
| [`81e6373`](81e6373.txt) | 2026-12-22 | docs(ai4se): record overview pass-rate denominator fix | — |
| [`163bec8`](163bec8.txt) | 2026-12-22 | feat(report): 单次运行 JSON/Markdown 报告导出（A2） | m1.md、stages.md |
| [`8fc2c35`](8fc2c35.txt) | 2026-12-22 | docs(report): 同步 A2 报告导出契约、手册、测试清单与 AI4SE 记录 | — |
| [`d03780d`](d03780d.txt) | 2026-12-22 | docs(ai4se): regenerate commit archive after A2 | — |
| [`f3d6902`](f3d6902.txt) | 2026-12-22 | fix(ui): 简化数据集与契约页装载区并改用现代文件夹选择框 | m1.md |
| [`960a0be`](960a0be.txt) | 2026-12-22 | docs(ui): 同步数据集与契约页易用性调整的说明与测试清单 | — |
| [`18c4c4e`](18c4c4e.txt) | 2026-12-22 | docs(ai4se): regenerate commit archive after pack page UX fixes | — |
| [`304a276`](304a276.txt) | 2026-12-22 | fix(ui): enable per-monitor-v2 DPI awareness in native dialog helper | — |
| [`fdc2255`](fdc2255.txt) | 2026-12-22 | docs(ai4se): regenerate commit archive after DPI awareness fix | — |
| [`bf33c27`](bf33c27.txt) | 2026-12-23 | fix(ui): keep trend chart points and value pill inside the plot | m1.md |
| [`7712a6d`](7712a6d.txt) | 2026-12-23 | docs(ai4se): record trend chart clipping fix | — |
