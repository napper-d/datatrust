# scripts — 仓库级工具

> Owner：M1 ｜ 更新：2026-12-22（P0 通用化后）｜ 只在本地或 CI 运行，不属于后端运行时（`bootstrap` 包会调用 `run_bootstrap.py` 与 `native_dialog.ps1`）。

## 契约与 golden

| 脚本 | 用途 | 输入 | 输出 |
|---|---|---|---|
| `check_pack.py` | **通用** pack 校验（不写死 pack 名、数量、引擎名） | `packs/<id>/` 或省略（默认 `movie-dw`） | 退出码 + 摘要 + ERROR/WARN |
| `validate_pack.py` | 兼容入口 = `check_pack.py movie-dw` | `packs/movie-dw/` | 同上 |
| `packyaml.py` | 极简 YAML 子集解析器（stdlib，供上面的校验/编排脚本用，不依赖 PyYAML） | — | 被 `check_pack.py` / `run_bootstrap.py` / `make_golden.py` 引用 |
| `make_golden.py` | 把可信来源的 rows 编码成 golden JSON 并登记来源（**不执行 SQL、不判定对错**） | rows JSON/CSV、列名、来源、版本 | `golden/<CASE>.json` + `SOURCES.md` |
| `import_golden.py` | 把 ETL bench golden 转成 DataTrust 契约格式 | `bench/catalog/golden/` | `packs/movie-dw/golden/` |
| `crosscheck_postgres.py` | 用 PG 抽样库核对 golden（M2 工具） | `movie_dw_sample` | 差异报告 |

## 数据装载

| 脚本 | 用途 |
|---|---|
| `run_bootstrap.py` | 解析 `packs/<id>/bootstrap.yaml`，展开 `${DATA_DIR}` / `${ETL_REPO}` / `${REPO_ROOT}` / `${PACK_DIR}` / `${ENV:default}` 变量，拼装并顺序执行 `pg` / `hive` / `neo4j` / `script` 步骤；支持 `--steps` / `--var KEY=VALUE` / `--force` / `--dry-run`；不启动容器 |
| `bootstrap_pack.ps1` | `run_bootstrap.py` 的 PowerShell 封装（`-Pack` `-DataDir` `-EtlRepo` `-Steps` `-Var` `-Force` `-DryRun` `-Python`） |
| `bootstrap_demo.ps1` | 一键起 compose 容器（postgres/neo4j/activemq + `--profile hive` 的 spark）并调用 `bootstrap_pack.ps1 -Pack movie-dw`；支持 `-SkipPostgres` / `-SkipNeo4j` / `-SkipSpark` / `-ForceExportParquet` |
| `loaders/pg_load.py` | 通用 PostgreSQL loader：建库 → 执行 schema/derived SQL → SQLite 导出 CSV → `COPY` → 逐表核对行数；`--guard-suffix` 库名守卫 |
| `loaders/hive_load.ps1` | 通用 Hive/Spark loader：复制 Parquet → 替换 DDL 占位符 → 从 `col=value` 目录自动发现分区生成 `ADD PARTITION` → beeline 执行 → 逐表行数冒烟；可选先调用外部导出脚本 |
| `loaders/neo4j_load.ps1` | 通用 Neo4j loader：停容器 → `neo4j-admin database import full`（节点/关系文件可显式给或按 CSV 表头自动识别）→ 启动 → 等 `cypher-shell` 就绪 → 标签计数 |
| `load_sample_pg.py` | `loaders/pg_load.py` 的兼容薄封装（默认 `movie_dw_sample`、`_sample` 守卫、movie-dw 的表顺序与 pack 内 schema/derived） |
| `native_dialog.ps1` | 后端原生选择框（`-Mode Directory/File -OutFile <UTF-8 结果文件>`）：Directory 用现代 `IFileOpenDialog`（`FOS_PICKFOLDERS`），File 用 `OpenFileDialog`；启动时声明 per-monitor-v2 DPI 感知避免缩放屏上发糊；不直接手跑 |

`docker/hive/load_sample.ps1`、`docker/neo4j/load_sample.ps1` 同样是 `loaders/*.ps1` 的兼容薄封装。

## 现有用法

```powershell
# 校验任意 pack（省略参数默认 movie-dw）
python -X utf8 -B scripts/check_pack.py
python -X utf8 -B scripts/check_pack.py packs/_template

# 看 bootstrap 将执行什么命令（不真正执行）
python -X utf8 -B scripts/run_bootstrap.py --pack movie-dw --data-dir <数据目录> --dry-run

# 只装载一个步骤 / 一个 pack
powershell -ExecutionPolicy Bypass -File scripts/bootstrap_pack.ps1 -Pack movie-dw -DataDir <目录> -Steps postgres
```

### check_pack.py

- ERROR（退出码非零）：`suite.yaml` 结构/引擎名/`tables`/golden 引用、golden 与 fixture 格式与 `rowCount`、
  `engines/*.yaml` 必填字段/`readOnly`/密码占位符/文件名与 `name` 一致、`rules.yaml` 规则与 `engine` 声明、
  `gate.yaml` 结构、`bootstrap.yaml` 步骤 id/loader/`script` 文件/`password` 占位符。
- WARN（不阻断）：查询文件缺失（运行时记 `ERROR`）、缺 `rules.yaml` / `gate.yaml` / `bootstrap.yaml`、用例未声明 `tables`。
- 改了 `suite.yaml`、golden、fixture、engine、rules、gate 或 bootstrap 之后都跑一次；CI 也会跑。

### make_golden.py

```powershell
python -X utf8 -B scripts/make_golden.py --case-id Q01 --columns id,name `
  --rows rows.json --out packs/my-pack/golden/Q01.json `
  --source manual-spec --source-db docs/spec.md --version 20261222-sample --params '{"limit": 10}'
```

- `--rows` 支持对象数组 JSON（按 `--columns` 取值）或带表头 CSV；列宽不一致/重复列/缺列直接报错。
- `--out` 为 `.json` 文件或目录；来源追加/更新到 `<golden_dir>/SOURCES.md`（按 caseId + variant 幂等）。
- `--source` 以 `candidate:` 开头会被拒绝；不执行 SQL，不比较数值。
- 详细说明见 [`docs/extending.md`](../docs/extending.md) §3.2。

### load_sample_pg.py（兼容薄封装）

```powershell
python scripts/load_sample_pg.py --sqlite "../数据存储与管理/final/data/sample.sqlite"
```

- 转发到 `scripts/loaders/pg_load.py`，默认库 `movie_dw_sample`、守卫后缀 `_sample`、schema 在
  `packs/movie-dw/bootstrap/schema.sql`、派生表在 `packs/movie-dw/bootstrap/derived.sql`。
- 建库 → 建 13 张表 → 装载 10 张基础表 → 重算 3 张派生表（`entity_review_score` / `movie_review_year` /
  `genre_entity_count`）→ 逐表对比 SQLite 与 PG 行数，不一致返回非零退出码。
- **库名守卫**：拒绝重建不以 `_sample` 结尾的库，防止误删全量 `movie_dw`。
- 已用 golden 反验：B01（基础表）、B02/B08/B11（三张派生表）逐行一致。

### import_golden.py

```powershell
python scripts/import_golden.py `
  --source "../数据存储与管理/final/bench/catalog/golden" `
  --target packs/movie-dw/golden
```

- 只做结构转换，不重算数值；bench 的 `rows` 是对象数组，输出按 `columns` 顺序的数组。
- 文件名带变体的（`B03.quarter`、`B14.series`）会写入 `variant` 字段。
- 覆盖已有文件前确认 `goldenVersion` 是否变化；变化必须通知全员。

## 约定

- 脚本必须可重复执行，输出稳定（同样的输入得到同样的字节）。
- 不把凭据、绝对路径写进脚本；路径用参数传入，密码用 `${ENV:default}` 占位符。
- `.ps1` 要么纯 ASCII，要么带 UTF-8 BOM（Windows PowerShell 5.1 对无 BOM 非 ASCII 按 ANSI 解析）。
- 新增 pack / 引擎不需要改脚本；若确实需要新的 loader，按 `docs/extending.md` 的 `loader: script` 逃生口或扩展 `run_bootstrap.py` 的 `ALLOWED_OPTIONS`。
- 生成物进仓库，生成脚本也进仓库，保证可追溯。
