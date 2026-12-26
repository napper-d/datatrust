# 被引用 commit 的 `git show` 存档

> 由 `scripts/export_ai4se_commits.py` 生成，请勿手改；交付前重新运行即可刷新。
> 覆盖范围：被 `docs/ai4se/*.md` 引用的 76 个 commit（截至生成时）。
> 每个文件是对应 commit 的 `git show --format=fuller --stat --patch` 输出（已排除 `docs/ai4se/commits` 自身）；
> 合并提交使用 `-m --first-parent`，展示相对第一父提交带进来的改动。

| Commit | 日期 | 主题 | 被引用于 |
|---|---|---|---|
| [`07659b7`](07659b7.txt) | 2026-12-10 | chore: initial scaffold for DataTrust acceptance platform | m1.md、m4.md、phase-1-scaffold.md、stages.md |
| [`ecab12b`](ecab12b.txt) | 2026-12-10 | feat(pack): import real bench golden, align suite with 17 contracts, add kickoff | m1.md、stages.md |
| [`291be2d`](291be2d.txt) | 2026-12-10 | docs: align query counts, gate policy v1.0, add scripts README | m1.md、stages.md |
| [`3d4811e`](3d4811e.txt) | 2026-12-10 | refactor(scope): follow ETL contract with 33 implementations | stages.md |
| [`2f59031`](2f59031.txt) | 2026-12-10 | feat(issue): collapse lifecycle to 4 states | stages.md |
| [`78b62ea`](78b62ea.txt) | 2026-12-11 | feat(evidence): track evidence source per test result | stages.md |
| [`6f373fe`](6f373fe.txt) | 2026-12-11 | docs: clarify golden vs actual, and single-node Hive sufficiency | stages.md |
| [`067f906`](067f906.txt) | 2026-12-11 | feat(docker): add single-node Spark for Hive, drop synthetic fixtures | stages.md |
| [`8eefe69`](8eefe69.txt) | 2026-12-11 | feat(api): import suite.yaml, run API, issue ledger, unified errors | stages.md |
| [`ce1f148`](ce1f148.txt) | 2026-12-11 | feat(gate): evaluate acceptance gate and sync the issue ledger | stages.md |
| [`599792a`](599792a.txt) | 2026-12-11 | feat(web): wire the console to the real API | stages.md |
| [`466482f`](466482f.txt) | 2026-12-11 | feat(issues): let people log findings by hand | stages.md |
| [`93f791f`](93f791f.txt) | 2026-12-14 | feat(contract): carry evidence source on results and register engines from the pack | m1.md、stages.md |
| [`21e3630`](21e3630.txt) | 2026-12-14 | feat(suite): add the single-case execution path from plan to evidence | m1.md、stages.md |
| [`65fcf72`](65fcf72.txt) | 2026-12-14 | feat(diff): show golden and engine rows side by side per case | m1.md、stages.md |
| [`b71878b`](b71878b.txt) | 2026-12-14 | docs(contract): bump to v1.1 and list the additive changes | stages.md |
| [`30bf253`](30bf253.txt) | 2026-12-14 | fix(ui): stop the run status from impersonating the gate verdict | stages.md |
| [`9f5a710`](9f5a710.txt) | 2026-12-14 | feat(pack): show where contract files go and what is still missing | stages.md |
| [`61bb255`](61bb255.txt) | 2026-12-14 | docs: align the task cards with the code before the team starts | m2.md、m4.md、stages.md |
| [`b98d3da`](b98d3da.txt) | 2026-12-14 | feat(data): build the acceptance database the golden files were made from | m2.md、stages.md |
| [`73b616b`](73b616b.txt) | 2026-12-14 | docs(runbook): note that sample.sqlite is a generated file, absent after a fresh clone | m3.md、m4.md |
| [`a2ae025`](a2ae025.txt) | 2026-12-17 | 完成归一化和行哈希 | m2.md、stages.md |
| [`feb8e5b`](feb8e5b.txt) | 2026-12-17 | fix(suite): retain null filters in movie golden parameters | m4.md、stages.md |
| [`0b4d09c`](0b4d09c.txt) | 2026-12-17 | feat(neo4j): run read-only Cypher and normalize graph cells | m4.md、stages.md |
| [`22cc724`](22cc724.txt) | 2026-12-17 | feat(pack): implement the twelve movie queries for Neo4j | m4.md、stages.md |
| [`1271a8d`](1271a8d.txt) | 2026-12-17 | test(neo4j): verify imported suite plans against sample goldens | m4.md、stages.md |
| [`19262bc`](19262bc.txt) | 2026-12-17 | 完成比较引擎，实现哈希匹配、浮点容差增广路匹配、字段级差异分析及Golden验证测试 | m2.md、stages.md |
| [`27b21fb`](27b21fb.txt) | 2026-12-17 | feat(lineage): trace downstream impact and historical gate evidence | m4.md、stages.md |
| [`e5c2b47`](e5c2b47.txt) | 2026-12-17 | docs(m4): record acceptance checks and review notes | m4.md、stages.md |
| [`c5ef506`](c5ef506.txt) | 2026-12-17 | 完成PostgreSQL查询执行器、数据库连接管理与Schema元数据探查，补充单元测试及集成测试 | m2.md、stages.md |
| [`5f04ede`](5f04ede.txt) | 2026-12-17 | 完成11条PostgreSQL基准查询，补充Golden一致性验证、API测试及相关文档 | m2.md、stages.md |
| [`be001d1`](be001d1.txt) | 2026-12-17 | 完成24项PostgreSQL数据质量规则配置，补充规则校验、抽样库验收测试及相关文档 | m2.md、stages.md |
| [`0bbd99e`](0bbd99e.txt) | 2026-12-17 | 完成比较引擎索引优化与B09查询性能优化，补充性能基准测试、Python Bench交叉验证及测试证据归档 | m2.md、stages.md |
| [`7cb4345`](7cb4345.txt) | 2026-12-17 | 完善一致性比较引擎文档，补充差异定位说明、PostgreSQL索引优化建议 | m2.md、stages.md |
| [`b2443b0`](b2443b0.txt) | 2026-12-17 | AI4SE | m2.md、stages.md |
| [`e44f638`](e44f638.txt) | 2026-12-18 | Merge pull request #2 from napper-d/feat/M2 | m2.md、stages.md |
| [`bb83af6`](bb83af6.txt) | 2026-12-18 | Merge remote-tracking branch 'origin/feat/m4-lineage' | m3.md、m4.md、stages.md |
| [`1196435`](1196435.txt) | 2026-12-18 | docs(ai4se): add five-stage index, inputs archive, and git show exports | m3.md |
| [`2a11fd6`](2a11fd6.txt) | 2026-12-21 | feat(m3): 完成 JMS 异步编排、Hive 执行器与 fixture 回放 | m3.md、stages.md |
| [`d7c6bc4`](d7c6bc4.txt) | 2026-12-21 | Merge remote-tracking branch 'origin/main' into feat/m3-orchestration | m3.md、stages.md |
| [`87ed5d0`](87ed5d0.txt) | 2026-12-21 | Merge pull request #3 from napper-d/feat/m3-orchestration | m3.md、stages.md |
| [`b440752`](b440752.txt) | 2026-12-21 | fix(backend): 关闭 JSP Servlet 自动注册，修复 hive-jdbc 导致的嵌入式 Tomcat 启动失败 | stages.md |
| [`f50a708`](f50a708.txt) | 2026-12-21 | feat(assertion): 实现 24 条可靠性断言的通用执行器并接入运行收尾 | m3.md、stages.md |
| [`7555bd3`](7555bd3.txt) | 2026-12-21 | feat(lineage): 覆盖与影响页接入真实 /api/lineage 接口 | stages.md |
| [`a24f34b`](a24f34b.txt) | 2026-12-22 | fix(demo): 统一 compose 管理三引擎抽样环境并补齐一键 bootstrap | m3.md、stages.md |
| [`dc840f2`](dc840f2.txt) | 2026-12-22 | feat(p0): 引擎配置化与通用 JDBC 执行器 | m1.md、m2.md、m3.md、stages.md |
| [`ac05d89`](ac05d89.txt) | 2026-12-22 | feat(p0): tables 进入 suite.yaml，新增通用 pack 校验与模板 | m1.md、m4.md、stages.md |
| [`1efad3c`](1efad3c.txt) | 2026-12-22 | feat(p0): 通用数据 loader、bootstrap.yaml 与统一装载入口 | m1.md、m3.md、stages.md |
| [`bb75b15`](bb75b15.txt) | 2026-12-22 | feat(p0): 页面一键装载（bootstrap 接口、原生目录选择与前端装载区） | m1.md、stages.md |
| [`b8a7aaa`](b8a7aaa.txt) | 2026-12-22 | fix(overview): separate implementation and case pass counts | m1.md、stages.md |
| [`163bec8`](163bec8.txt) | 2026-12-22 | feat(report): 单次运行 JSON/Markdown 报告导出（A2） | m1.md、stages.md |
| [`f3d6902`](f3d6902.txt) | 2026-12-22 | fix(ui): 简化数据集与契约页装载区并改用现代文件夹选择框 | m1.md |
| [`bf33c27`](bf33c27.txt) | 2026-12-23 | fix(ui): keep trend chart points and value pill inside the plot | m1.md |
| [`27a74e8`](27a74e8.txt) | 2026-12-23 | docs(ai4se): archive only cited commits and exclude archive path from patches | m3.md |
| [`e366f27`](e366f27.txt) | 2026-12-23 | fix(bootstrap): support fresh movie-dw exports and persist the Spark catalog | m4.md |
| [`4fd8cc5`](4fd8cc5.txt) | 2026-12-23 | feat(contracts): generate guarded movie-dw query drafts in a single request | m4.md |
| [`0efbd49`](0efbd49.txt) | 2026-12-23 | Merge pull request #5 from napper-d/codex/spark-bootstrap-fix | m1.md、m3.md、stages.md |
| [`fb156de`](fb156de.txt) | 2026-12-23 | docs(openapi): document lineage queries, examples and evidence models | m1.md、m4.md |
| [`98f13f1`](98f13f1.txt) | 2026-12-23 | docs(m4): clarify evidence lineage, coverage and Neo4j query semantics | m1.md、m4.md |
| [`221d3d0`](221d3d0.txt) | 2026-12-23 | docs(ai4se): index M4 decisions, checks and delivery evidence by phase | m1.md、stages.md |
| [`363901d`](363901d.txt) | 2026-12-23 | docs(openapi): 补充 M3 Run 与 Observation 端点 OpenAPI 注解 | m1.md、m3.md、stages.md |
| [`8ea7e25`](8ea7e25.txt) | 2026-12-23 | docs(ai4se): 补充 M3 五阶段记录 | m1.md、m3.md、stages.md |
| [`7ad5772`](7ad5772.txt) | 2026-12-23 | docs(m3): 同步 M3 模块文档 | m1.md、m3.md、stages.md |
| [`8c23ced`](8c23ced.txt) | 2026-12-23 | feat(ui): 升级测试报告与三库结果对比，前置 AI 查询草稿入口 | m1.md、stages.md |
| [`669a555`](669a555.txt) | 2026-12-23 | Merge pull request #7 from napper-d/docs/m3-openapi-ai4se | m1.md、m3.md、stages.md |
| [`f0e9613`](f0e9613.txt) | 2026-12-23 | Merge pull request #6 from napper-d/docs/m4-openapi-ai4se | m1.md、stages.md |
| [`6c513f6`](6c513f6.txt) | 2026-12-23 | Merge PR feat(ui): 升级测试报告与三库结果对比（codex/report-ui-local / 8c23ced） | m1.md、stages.md |
| [`1349af5`](1349af5.txt) | 2026-12-24 | docs(openapi): 补齐 M1 端点与共享 DTO 的 OpenAPI 注解并清理错误模型口径 | m1.md、stages.md |
| [`f43948f`](f43948f.txt) | 2026-12-24 | docs(ai4se): 归档 1349af5 的 git show 到 commits/ 并刷新索引 | m1.md |
| [`bb4c6d1`](bb4c6d1.txt) | 2026-12-25 | docs(openapi): 补充运行结果、差异与断言响应模型的字段说明和示例 | m1.md、m2.md、stages.md |
| [`dfed8ad`](dfed8ad.txt) | 2026-12-25 | docs(ai4se): 补齐M2五阶段开发记录及验证证据 | m1.md、stages.md |
| [`b2607d1`](b2607d1.txt) | 2026-12-25 | docs(m2): 同步比较引擎与PostgreSQL模块文档 | m1.md、stages.md |
| [`8525a8b`](8525a8b.txt) | 2026-12-26 | merge: 合并 PR #9 M2 OpenAPI 字段说明、AI4SE 五阶段记录与模块文档 | m1.md、m2.md、stages.md |
| [`fd0164e`](fd0164e.txt) | 2026-12-26 | feat(pack): 补齐 movie-dw 三引擎实现至 51 个 | m1.md、stages.md |
| [`cfc7499`](cfc7499.txt) | 2026-12-26 | test: 从 pack 元数据派生测试期望值 | m1.md、stages.md |
| [`5906086`](5906086.txt) | 2026-12-27 | feat(gate): 运行时读取 pack 的 gate.yaml（A5） | m1.md、stages.md |
