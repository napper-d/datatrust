# scripts — 仓库级工具

> Owner：M1 ｜ 只在本地或 CI 运行，不属于后端运行时。

| 脚本 | 用途 | 输入 | 输出 |
|---|---|---|---|
| `import_golden.py` | 把 ETL bench golden 转成 DataTrust 契约格式 | `bench/catalog/golden/` | `packs/movie-dw/golden/` |
| `validate_pack.py` | 校验套件/golden/fixture 结构一致 | `packs/movie-dw/` | 退出码 + 摘要 |
| `load_sample_pg.py` | 把 `sample.sqlite` 装进 PostgreSQL 的 `movie_dw_sample` | `sample.sqlite` | 可跑验收的 PG 库 |
| `sql/movie_dw_sample_schema.sql` | `movie_dw_sample` 的建表 DDL（13 张表 + 索引 + 外键） | — | 被 `load_sample_pg.py` 使用 |

## load_sample_pg.py

```bash
python scripts/load_sample_pg.py --sqlite "../数据存储与管理/final/data/sample.sqlite"
```

- 建库 → 建表 → 装载 10 张基础表 → 重算 3 张派生表（B02/B08/B11 要用）。
- **库名守卫**：拒绝重建不以 `_sample` 结尾的库，防止误删全量 `movie_dw`。
- 装完会逐表对比 SQLite 与 PG 的行数，不一致返回非零退出码。
- 已用 golden 反验：B01（基础表）、B02/B08/B11（三张派生表）逐行一致。

## import_golden.py

```bash
python scripts/import_golden.py \
  --source "../数据存储与分析/final/bench/catalog/golden" \
  --target packs/movie-dw/golden
```

- 只做结构转换，不重算数值。
- bench 的 `rows` 是对象数组；输出是按 `columns` 顺序的数组。
- 文件名带变体的（`B03.quarter`、`B14.series`）会写入 `variant` 字段。
- 覆盖已有文件前请确认 `goldenVersion` 是否变化；变化必须通知全员。

## validate_pack.py

```bash
python scripts/validate_pack.py
```

- 检查 golden/fixture 的 JSON 结构与 `rowCount`。
- 检查 `suite.yaml` 的 17 条用例、33 条实现（postgres 11 / hive 10 / neo4j 12）。
- 检查 `suite.yaml` 引用的 golden 是否存在。
- 改了 `suite.yaml`、golden 或 fixture 之后必须跑一次；CI 也会跑。

## 约定

- 脚本必须可重复执行，输出稳定（同样的输入得到同样的字节）。
- 不把凭据、绝对路径写进脚本；路径用参数传入。
- 生成物进仓库，生成脚本也进仓库，保证可追溯。
