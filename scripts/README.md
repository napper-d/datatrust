# scripts — 仓库级工具

> Owner：M1 ｜ 只在本地或 CI 运行，不属于后端运行时。

| 脚本 | 用途 | 输入 | 输出 |
|---|---|---|---|
| `import_golden.py` | 把 ETL bench golden 转成 DataTrust 契约格式 | `bench/catalog/golden/` | `packs/movie-dw/golden/` |
| `validate_pack.py` | 校验套件/golden/fixture 结构一致 | `packs/movie-dw/` | 退出码 + 摘要 |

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
