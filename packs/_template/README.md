# 模板 pack（`_template`）

这是一个**最小可校验**的 pack 模板，不是可直接用于验收的数据包。目录名以下划线开头，后端扫描
`packs/` 时会忽略它（不会被自动选中，也不会被 `check_pack.py` 默认检查）。

## 复制后怎么用

1. 复制整个目录并改名，例如 `packs/my-pack/`（目录名建议与 `suite.yaml` 的 `suite.id` 一致）。
2. 修改 `suite.yaml`：`suite.id`、`dataset`、`version`、用例列表；每条用例声明 `tables`（血缘用的逻辑表名）、
   `output`、`key`、`golden` 与 `implementations`。
3. 在 `engines/` 下为每个引擎写一份 `<engine>.yaml`（文件名与 `name` 一致）：
   - 任意 JDBC 数据库：`type: JDBC`，`url` / `username` / `password` 全写在 YAML，密码只写 `${ENV:default}` 占位符；
   - 非 JDBC 引擎：需要后端有一个 `QueryExecutor` SPI 实现类，其 `engineType()` 等于这里的 `type`。
4. 把查询文件放进 `queries/<engine>/`（SQL 用 `:name` 参数，Cypher 用 `$name` 参数；可选参数缺失时自动补 NULL）。
5. 用可信来源生成 golden（不执行 SQL、不判定对错，只编码并登记来源）：

   ```powershell
   python scripts/make_golden.py --case-id Q01 --columns id,name --rows rows.json `
     --out packs/my-pack/golden/Q01.json --source manual-spec `
     --source-db spec.md --version 20261222-sample --params '{"limit": 10}'
   ```

   不要把被测引擎自己的输出当作 golden 来源；`source: candidate:*` 会被拒绝。
6. 按需修改 `rules.yaml`（数据断言，可选 `engine`，默认 `postgres`）与 `gate.yaml`（Gate 策略）。
7. 修改 `bootstrap.yaml`：把数据装载步骤写成 `pg` / `hive` / `neo4j` 通用 loader 或 `loader: script` 逃生口；
   路径可用 `${DATA_DIR}`、`${ETL_REPO}` 变量。
8. 校验：

   ```powershell
   python scripts/check_pack.py packs/_template
   python scripts/check_pack.py my-pack
   ```

9. 重启后端（或在页面点击导入套件）后，`engines/*.yaml` 会自动注册到 `engine_profile`；
   然后在页面「契约包」面板导入 `suite.yaml`、运行、装载数据。

## 字段速查

| 文件 | 作用 | 必填 |
|---|---|---|
| `suite.yaml` | 用例契约、参数、输出列、`tables`、golden 与实现文件 | 是 |
| `engines/<name>.yaml` | 引擎连接配置（只读，密码用 `${ENV:default}`） | 是 |
| `queries/<engine>/*` | 各引擎查询正文 | 是（缺失时导入不阻断，运行得 ERROR） |
| `golden/*.json` | 标准答案（`make_golden.py` 生成或从可信来源转换） | 是 |
| `rules.yaml` | 数据断言（24 项规则同构，可自由增减） | 否（缺失时无断言） |
| `gate.yaml` | Gate 策略（默认 100% 口径） | 否（运行时读取；缺失用后端默认策略） |
| `bootstrap.yaml` | 页面/脚本一键装载步骤 | 否（缺失时手工装载） |
| `fixtures/recorded/*.json` | 离线回放 fixture（`demoMode: fixture` 时使用） | 否 |
