# 全流程验收测试清单（手动测试流程）

> Owner：M1 ｜ 更新：2026-12-22 ｜ 适用代码：`feat/extensible-p0`（P0 `29b8fbf` + A2 报告导出 `163bec8`）
>
> 目的：按真实用户路径验证 **导入契约 → 装载数据 → 异步运行 → 归一化比较 → 24 项断言 → 问题台账 → Gate → 报告导出 → 覆盖与影响** 整条闭环。
> 预计耗时：已有环境约 25–40 分钟；从零冷启动另加约 15 分钟。
> 结果记录：每条用例标 **PASS / FAIL / 跳过**，失败时按 §9 模板把「用例编号 + 现象 + 截图 + 日志尾部」发给 M1。

---

## 0. 环境准备

### 0.1 检查当前环境（助手已启动时）

| 检查 | 命令 / 位置 | 期望 |
|---|---|---|
| 容器 | `docker compose -f docker/docker-compose.yml ps` | `datatrust-postgres` healthy、`datatrust-neo4j` healthy、`datatrust-activemq` Up、`datatrust-spark` healthy |
| 后端健康 | `curl.exe -s http://localhost:8080/actuator/health` | `{"status":"UP"}` |
| 前端 | 浏览器打开 <http://localhost:5174>（5173 被占用时 Vite 自动 +1） | 能打开「验收概览」，右上角显示 `API UP` |
| 元数据库 | 页面左下角显示 `契约 movie-dw@20261202`、`3 / 3` 引擎 | 不出现 `无法连接后端 API` |

### 0.2 从零冷启动（可选；交付前建议做一次）

> 前置：Docker Desktop 运行中、JDK 21、Maven 3.9+、Node 20+、Python 3、PowerShell 5.1；
> 准备 ETL 仓库路径（含 `data/sample.sqlite` 与 `warehouse/graph/output/sample/`），下文记作 `<ETL_REPO>`，本机是
> `D:\000folder\000lessons\数据存储与管理\final`。

```powershell
# 1) 起 compose（postgres / neo4j / activemq，Hive 用 --profile hive）并装载三套同源抽样数据（约 9 分钟）
powershell -ExecutionPolicy Bypass -File scripts/bootstrap_demo.ps1 -EtlRepo '<ETL_REPO>'

# 2) 后端（必须从你自己的交互式终端启动：原生目录对话框需要桌面会话）
mvn -f backend/pom.xml spring-boot:run

# 3) 前端（另开终端）
cd frontend
npm install
npm run dev
```

- 后端启动后 Flyway 自动执行 V1–V5；首次启动约 1–2 分钟。
- 也可以跳过第 1 步，在页面「装载数据」里完成数据装载（见 T1.4）。

---

## 1. 契约包与数据装载（「数据集与契约」面板）

入口：点击左侧栏顶部数据集按钮 **`movie-dw · 17 cases · 33 impls`**，打开「数据集与契约」抽屉。

| 编号 | 操作 | 期望结果 | 必做 |
|---|---|---|---|
| T1.1 | 查看 `movie-dw` 卡片 | 状态 `已导入 · #1`；检查项 `suite.yaml`、`查询文件`、`golden`、`rules.yaml`、`engines`、`gate.yaml`、`bootstrap.yaml` 全部绿色 OK；无「还缺 N 个文件」 | ✅ |
| T1.2 | 查看卡片底部操作按钮 | 只有「装载数据」「重新导入」，没有「打开目录」按钮 | ✅ |
| T1.3 | 点「装载数据」展开装载区 | 显示 3 个步骤：`postgres`（PostgreSQL）、`neo4j`（Neo4j）、`hive`（Hive/Spark），默认全部勾选；只有一个「数据目录（ETL 仓库根目录）」输入框（附「选择目录」按钮，无省略号）和「强制重建」复选框；没有「打开目录」「刷新计划」按钮 | ✅ |
| T1.4 | 点「选择目录」→ 在弹出的现代文件夹选择框里选一个目录 → 确定 | 路径回填到输入框；**这是唯一需要桌面手动确认的原生对话框**；窗口为资源管理器风格的现代选择框（不是旧式树状「浏览文件夹」），标题栏显示「选择数据目录（ETL 仓库根目录，含 data/sample.sqlite）」 | ✅ |
| T1.5 | 再点「选择目录」→ 点「取消」 | 输入框保持原值；页面不报错、不弹红条 | ✅ |
| T1.6 | 在「数据目录」填 `<ETL_REPO>`，只勾 `postgres` → 点「一键装载数据」 | 出现任务卡片：`装载中…`；日志实时滚动；约 1 分钟后变 `装载成功 · exit 0`；日志含「10 张基础表」「3 张派生表」「行数核对 OK」「Bootstrap finished: 1 step(s) OK」；上方提示「数据装载完成（postgres）」 | ✅ |
| T1.7 | 全量装载（可选，约 9 分钟）：3 个步骤全勾 →「一键装载数据」 | 日志依次出现 `pg_load`、Neo4j 导入（`5 node files, 4 relationship files` + 启动就绪）、Hive（`10 tables, 178 partitions`）；最终 `SUCCEEDED exit 0` | 可选 |
| T1.8 | 装载中再次点「一键装载数据」 | 按钮禁用；若用 API 并发触发，第二次返回 `409 STATE_CONFLICT` | 可选 |
| T1.9 | 在「数据目录」填一个不存在的路径（如 `C:\nope-dir-xyz`）→「一键装载数据」 | 红色提示 `数据目录不存在：...`（HTTP 400），不创建任务 | ✅ |
| T1.10 | 点「重新导入」 | 提示 `已导入 movie-dw：17 用例 / 33 实现`；重复导入幂等，不产生新套件 | ✅ |
| T1.11 | 点抽屉底部「重新扫描」 | 提示「已重新扫描 packs/ 目录」；卡片状态不变 | 可选 |
| T1.12 | 负向 API：`curl.exe -s http://localhost:8080/api/packs/nope/bootstrap` | `404` + `{"code":"PACK_NOT_FOUND",...}` | 可选 |
| T1.13 | 负向 API：`curl.exe -s -X POST http://localhost:8080/api/packs/movie-dw/bootstrap -H "Content-Type: application/json" -d "{\"steps\":[\"nope\"]}"` | `400 INVALID_REQUEST`，消息含「未知步骤：nope（可用步骤：postgres, neo4j, hive）」 | 可选 |
| T1.14 | 负向 API：`curl.exe -s -X POST http://localhost:8080/api/system/open-directory -H "Content-Type: application/json" -d "{\"path\":\"C:\\nope-dir-xyz\"}"` | `400 INVALID_REQUEST` | 可选 |

> 如果「选择目录」没有弹出窗口：确认后端是从你自己的终端启动的（不是助手 shell / 服务进程），且本机是 Windows 桌面会话。

---

## 2. 新建运行与 Gate（核心闭环）

入口：页面右上角「新建运行」。

| 编号 | 操作 | 期望结果 | 必做 |
|---|---|---|---|
| T2.1 | 点「新建运行」→ 查看弹窗 | 标题「新建验收运行」；测试套件默认 `movie-dw（17 用例 / 33 实现）`；契约版本只读 `movie-dw@20261202`；被测构建/提交默认带出上次运行的值 | ✅ |
| T2.2 | 被测构建填 `manual-test`，被测提交填当前 commit 短哈希，触发方式选「人工验收」→ 点「启动验收」 | 弹窗关闭并跳到「运行」页，抽屉自动打开；提示「已创建 RUN-00xx，等待执行」；状态 `待执行 → 运行中 → 已完成`（约 40 秒） | ✅ |
| T2.3 | 等待运行结束，看抽屉顶部 | 状态 `已完成`；Gate `PASS`；契约版本 `20261202`；用例 `17 通过 / 0 失败`；引擎结果 PostgreSQL 11/11、Hive 10/10、Neo4j 12/12；用例明细表 17 行 | ✅ |
| T2.4 | 看运行列表（关闭抽屉） | 新运行排在第一行；用例列 `17/17`；Gate 列 `PASS`；开始时间正确 | ✅ |
| T2.5 | 打开「证据」页 | Gate 卡片显示 `PASS`、`通过`、评分 `100`；`一致性证据通过率 33/33`；阻塞项 0；33 条一致性 + 24 条可靠性，全部 `PASS` | ✅ |
| T2.6 | 在证据页筛选「可靠性」 | 24 条断言；每行带 `smoke · 抽样库` 标记；点任意一条打开抽屉：显示观测值/阈值、说明、校验 SQL、「样本范围」为 `抽样库 smoke · N 行` | ✅ |
| T2.7 | 在证据页点「重新评估」 | 提示「Gate 已重新评估：PASS」；结论不变（不会出现 PASS 变 BLOCK 的不一致） | ✅ |
| T2.8 | 打开「差异」页 | 显示无差异（`本轮所有用例都与 golden 一致` 或空态），不伪造差异行 | ✅ |
| T2.9 | 打开「概览」页 | 最近运行为刚才的运行；用例通过率 100%；验收 Gate `PASS`；引擎状态 3/3 UP | ✅ |
| T2.10 | 打开「覆盖」页 | 覆盖矩阵 17 契约 × 3 引擎，33 个实现项全部有结果（`PASS`）；点击任意契约行可展开证据链；点「导出 Mermaid」提示已复制，粘贴出来是 `flowchart LR` 开头的文本 | ✅ |
| T2.11 | 在「覆盖」页点击某个表节点（如 `product`） | 侧栏显示「影响分析」：读取该表的契约/实现/下游节点；不出现报错 | ✅ |

### 负向链路（可选；建议用停引擎的方式验证一次）

| 编号 | 操作 | 期望结果 | 必做 |
|---|---|---|---|
| T2.12 | 停止一个引擎容器（例如 `docker stop datatrust-neo4j`）→ 新建运行 → 等结束 | Neo4j 的 12 条结果记为 `ERROR`（不伪造 PASS）；Gate 变 `BLOCK`；运行页/证据页/差异页都如实显示失败；「发现」页自动生成问题单（状态 `待处理`） | 可选 |
| T2.13 | 恢复容器（`docker start datatrust-neo4j`，等 healthy）→ 再新建运行 → 等结束 | 全部 `PASS`、Gate `PASS`；上次自动生成的问题单自动变为 `已关闭` | 可选 |
| T2.14 | 对历史运行 #9 打开证据页/差异页 | 如实显示 `BLOCK` 与失败项，与历史数据一致 | 可选 |

> 负向测试完成后请确认 `docker compose -f docker/docker-compose.yml ps` 三引擎都恢复 healthy，再做后续测试。

---

## 3. 报告导出（A2：JSON + Markdown，粒度仅一次运行）

| 编号 | 操作 | 期望结果 | 必做 |
|---|---|---|---|
| T3.1 | 打开「运行」页 → 点一次运行打开抽屉 → 点底部「导出 JSON」 | 浏览器下载 `datatrust-run-<id>.json`；页面提示「报告已导出：datatrust-run-<id>.json」 | ✅ |
| T3.2 | 同一抽屉点「导出 Markdown」 | 下载 `datatrust-run-<id>.md`；用记事本/VS Code 打开是中文 Markdown | ✅ |
| T3.3 | 打开「证据」页 → 点右上角「导出 JSON」/「导出 Markdown」 | 导出的是当前选中运行；结果与 T3.1/T3.2 一致 | ✅ |
| T3.4 | 检查 JSON 内容 | 顶层含 `schemaVersion`、`generatedAt`、`run`、`gate`、`summary`、`conformance`、`reliability`、`issues`、`notes`；`run.id` 等于运行号；`gate.decision` 为 `PASS`、`score` 100；`summary.conformancePassed/Total = 33/33`、`reliabilityPassed/Total = 24/24`；`conformance` 33 条、`reliability` 24 条 | ✅ |
| T3.5 | 检查 Markdown 内容 | 依次包含：标题 `DataTrust 验收报告 · 运行 #<id>`、元信息表、`## 1. 结论摘要`、`## 2. 一致性结果（33 个实现）`、`## 3. 可靠性断言（24 条，scope = sample）`、`## 4. 本次运行关联的问题单`、`## 5. 报告范围说明`；数字与页面一致 | ✅ |
| T3.6 | 导出一次失败/阻断运行（如历史 #9）的报告 | Gate 结论如实写 `BLOCK` 及理由列表；失败项、问题单齐全；不把 `RECORDED` 写成 `LIVE` | ✅ |
| T3.7 | 负向 API：`curl.exe -s -o NUL -w "%{http_code}" http://localhost:8080/api/reports/999999` | `404`（`NOT_FOUND`） | 可选 |
| T3.8 | 负向 API：`curl.exe -s -o NUL -w "%{http_code}" "http://localhost:8080/api/reports/1?format=pdf"` | `400`（`INVALID_REQUEST`，可选格式 json / md） | 可选 |
| T3.9 | 同一运行重复导出 | 每次按当前数据重新渲染；`report` 表每个 `(run_id, format)` 只保留一行快照 | 可选 |

---

## 4. 问题台账与状态机

入口：左侧栏「发现」。

| 编号 | 操作 | 期望结果 | 必做 |
|---|---|---|---|
| T4.1 | 查看看板四列 | `待处理 / 处理中 / 已接受 / 已关闭`；顶部统计条与列内数量一致；历史问题可见（人工登记的带「人工」标签） | ✅ |
| T4.2 | 点「新建发现」→ 填标题（如 `manual-check-001`）、严重级别、描述 → 点「登记发现」 | 提示 `已登记问题 #<id>`；新卡片出现在「待处理」列，带「人工」标签；不绑定自动去重键 | ✅ |
| T4.3 | 点该卡片 → 抽屉里点「开始处理」 | 卡片移动到「处理中」；提示 `ISS-<id> 已更新为 FIXING`；处理记录新增一条 | ✅ |
| T4.4 | 再点「标记已关闭」→ 再点「重新打开」 | 状态依次 `CLOSED → OPEN`；每次都有处理记录 | ✅ |
| T4.5 | 负向：用 API 对一条 `CLOSED` 的问题执行非法流转 `PATCH /api/issues/<id>` body `{"status":"FIXING","actor":"test"}` | `409 STATE_CONFLICT`；问题状态不变 | 可选 |
| T4.6 | 再次运行后刷新「发现」页 | 人工登记的问题不会被自动同步关闭；自动建单的问题按运行结果自动关闭/重开 | 可选 |

> 说明：看板卡片上的「导出」按钮目前只弹演示提示（真实导出走 §3 的运行报告），不要用它验证导出。

---

## 5. API / OpenAPI 自检

| 编号 | 操作 | 期望结果 | 必做 |
|---|---|---|---|
| T5.1 | 打开 <http://localhost:8080/swagger-ui.html> | Swagger UI 正常加载，列出 engines / packs / suites / runs / gates / issues / lineage / reports / system 等分组 | ✅ |
| T5.2 | `curl.exe -s http://localhost:8080/api` | `{"name":"DataTrust","version":"0.1.0","status":"UP"}` | ✅ |
| T5.3 | `curl.exe -s http://localhost:8080/api/runs/999999` | `404` + `{"code":"NOT_FOUND","message":...,"details":...,"traceId":...}` | ✅ |
| T5.4 | `curl.exe -s "http://localhost:8080/api/reports/14?format=md"` | 直接返回 Markdown 文本（`Content-Type: text/markdown;charset=UTF-8`） | ✅ |
| T5.5 | `curl.exe -s "http://localhost:8080/api/reports/14?format=json"` | 直接返回 JSON 报告（`Content-Type: application/json;charset=UTF-8`） | ✅ |

---

## 6. 重启与持久化

| 编号 | 操作 | 期望结果 | 必做 |
|---|---|---|---|
| T6.1 | 在运行后端的终端 `Ctrl+C` 停止后端，再执行 `mvn -f backend/pom.xml spring-boot:run` | 约 1–2 分钟后 `/actuator/health` 为 UP | ✅ |
| T6.2 | 刷新前端页面 | 历史运行、Gate、证据、问题台账、覆盖页都还在；`movie-dw` 仍显示已导入 | ✅ |
| T6.3 | 重启后再导出一次报告 | 内容与重启前一致（数据在元数据库 `datatrust` 中） | ✅ |
| T6.4 | 重启前端开发服务器（可选） | 页面仍可打开，无需重新导入 | 可选 |

---

## 7. 浏览器与页面质量检查

| 编号 | 操作 | 期望结果 | 必做 |
|---|---|---|---|
| T7.1 | 依次访问 6 个页面：概览 / 运行 / 差异 / 证据 / 发现 / 覆盖，打开浏览器开发者工具 Console | 无红色报错（无 uncaught error / failed request） | ✅ |
| T7.2 | 窗口缩到约 1280×720 | 布局不横向溢出、表格可滚动、按钮可点 | 可选 |
| T7.3 | 刷新任意页面（如 `#evidence`） | 仍停留在当前页（hash 路由），不跳回概览 | 可选 |

---

## 8. 自动化回归（交付前由 M1 执行，用户可选复核）

```powershell
# 后端全量测试（约 5 分钟，230+ tests，需 Docker）
mvn -B -f backend/pom.xml test

# 前端生产构建
cd frontend; npm run build

# 契约包校验
python -X utf8 -B scripts/check_pack.py movie-dw
python -X utf8 -B scripts/check_pack.py packs/_template

# AI4SE commit 存档（交付前重跑）
python -X utf8 -B scripts/export_ai4se_commits.py
```

期望：`BUILD SUCCESS`（0 failures / 0 errors）、Vite build 成功、两个 pack 都 `OK`。

---

## 9. 结果记录与反馈模板

建议把每条用例的结果记成一行：

| 用例 | 结果 | 备注 / 截图 |
|---|---|---|
| T1.1 | PASS | |
| T1.4 | PASS | 对话框路径回填正常 |
| T3.1 | FAIL | 点了没反应，见截图 |

发现失败时，请按下面内容发给 M1（直接贴文字 + 截图即可）：

```text
用例编号：T3.1
时间：2026-12-22 16:xx
操作步骤：运行页 → 点 RUN-0014 → 导出 JSON
期望：下载 datatrust-run-14.json
实际：按钮无反应 / 弹出 500 错误
截图：（附上）
浏览器 Console 报错：（如有）
后端日志尾部（%TEMP%\datatrust-backend.log 最后 50 行）：
...
```

> 后端日志位置：`C:\Users\duby0\AppData\Local\Temp\datatrust-backend.log`（启动命令重定向到该文件时）；否则直接复制终端最后 50 行。
> 修复优先级：T1/T2/T3 阻断项优先，其余按严重程度排。

---

## 10. 明确不测 / 不在本清单内

- PDF 报告、slides、ZIP 交付包（用户要求先不碰 PDF，后续单独处理）。
- 全量 `movie_dw`（253,059 商品，只用于展示，不参与验收）。
- 在线编辑 `suite.yaml` / SQL（已拍板不做表单编辑器，契约走 git + YAML）。
- 多用户 / 登录 / RBAC / 多租户（L4 明确减法，不实现）。
- 性能压测与 Hive 现场性能断言。
