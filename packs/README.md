# packs — 契约包

一个目录就是一个契约包（pack），目录名就是 `packId`。平台不写死任何 pack 名字：
启动时扫这个目录（忽略 `_` 开头的目录，如 `_template`），界面上「数据集与契约」面板会逐项核对每个 pack 是否齐备。
完整的扩展步骤见 [`docs/extending.md`](../docs/extending.md)。

## 目录结构

```text
packs/
├── _template/                最小可校验模板（复制后改名使用；扫描与校验默认忽略）
└── movie-dw/
    ├── suite.yaml            用例、params、tables、输出列、key、golden 路径、实现列表
    ├── golden/<CASE>.json    golden 结果（列定义 + 行）；SOURCES.md 登记来源
    ├── queries/<engine>/*    SQL / Cypher 查询正文（任意引擎名子目录）
    ├── engines/<name>.yaml   引擎连接（type: JDBC 或 SPI 类型；密码写 ${ENV:default} 占位）
    ├── rules.yaml            数据质量断言（可选 engine，默认 postgres）
    ├── gate.yaml             Gate 策略
    ├── bootstrap.yaml        页面/脚本一键装载步骤（pg / hive / neo4j / script）
    ├── bootstrap/            建表 SQL、派生表 SQL、Hive DDL 等数据文件
    └── fixtures/recorded/    离线回放 fixture（demoMode: fixture）
```

## 新增一个 pack

1. 复制模板：`Copy-Item -Recurse packs/_template packs/<pack-id>`，按 `packs/_template/README.md` 修改。
2. `suite.yaml`：每条用例声明 `params`、`tables`（血缘逻辑表名）、`output`、`key`、`golden` 与
   `implementations`；引擎名任意（`^[a-z0-9][a-z0-9_-]*$`），`language` 可省略（沿用 `engines/<name>.yaml`）。
3. `engines/<name>.yaml`：任意 JDBC 数据库写 `type: JDBC`（零 Java 代码）；非 JDBC 引擎需要后端有对应
   `QueryExecutor` 实现类。密码只写 `${ENV:default}` 占位符。
4. golden 用 `scripts/make_golden.py` 从可信来源生成（只编码/校验/登记，不执行 SQL），或从 ETL bench 转换。
5. `bootstrap.yaml` 写装载步骤；路径用 `${DATA_DIR}` / `${ETL_REPO}` / `${REPO_ROOT}` 变量。
6. 校验：`python -X utf8 -B scripts/check_pack.py <pack-id>`（ERROR 必须清零，WARN 按需处理）。
7. 重启后端让 `engines/*.yaml` 自动注册；在页面「数据集与契约」→「重新扫描」→「导入」→「装载数据」；
   或命令行 `powershell -File scripts/bootstrap_pack.ps1 -Pack <pack-id> -DataDir <目录>`。

Schema 见 [`docs/contracts.md`](../docs/contracts.md) §3（`suite.yaml`）、§4（`engine.yaml`）、§5（`rules.yaml`）、
§6（`gate.yaml`）；`bootstrap.yaml` 与通用 loader 见 [`docs/extending.md`](../docs/extending.md) §3.3。

## 规则

- **不写死 pack 名。** 只有一个 pack 时导入可以省略 `packId`；有多个时必须显式指定。
- **版本走 git。** 契约的评审、diff、回滚都靠 git，平台不提供在线编辑器。
- **同名同版本幂等。** 同一 `dataset + name + version` 重复导入只更新结构，
  历史运行仍指向旧版本。
- **文件缺失不阻断导入**（golden 除外）。查询文件缺失时运行会把该实现记成 `ERROR`，
  不会伪造 PASS。
- **数据装载在 pack 内描述。** `bootstrap.yaml` + `bootstrap/` 是唯一来源，脚本与页面都执行同一份步骤；
  `scripts/bootstrap_demo.ps1` 只负责先起 compose 容器再调用 `bootstrap_pack.ps1 -Pack movie-dw`。
