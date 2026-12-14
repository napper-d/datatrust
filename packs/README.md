# packs — 契约包

一个目录就是一个契约包（pack），目录名就是 `packId`。平台不写死任何 pack 名字：
启动时扫这个目录，界面上「数据集与契约」面板会逐项核对每个 pack 是否齐备。

## 目录结构

```text
packs/
└── <pack-id>/
    ├── suite.yaml           用例、输出列、key、golden 路径
    ├── golden/<CASE>.json   golden 结果（列定义 + 行）
    ├── queries/postgres/*.sql
    ├── queries/hive/*.sql
    ├── queries/neo4j/*.cypher
    ├── engines/*.yaml       引擎连接（密码写 ${ENV} 占位）
    └── rules.yaml           数据质量规则
```

## 新增一个 pack

1. 建目录 `packs/<pack-id>/`，按上面的结构放文件。schema 见
   [`docs/contracts.md`](../docs/contracts.md) §3（`suite.yaml`）、§4（`engine.yaml`）、§5（`rules.yaml`）。
2. 点界面左侧的数据集按钮 →「重新扫描」。检查项会逐条列出还缺什么。
3. 齐了之后点「导入」，等价于
   `POST /api/suites/import?packId=<pack-id>`。

也可以直接用命令行确认：

```bash
curl http://localhost:8080/api/packs
```

## 规则

- **不写死 pack 名。** 只有一个 pack 时导入可以省略 `packId`；有多个时必须显式指定。
- **版本走 git。** 契约的评审、diff、回滚都靠 git，平台不提供在线编辑器。
- **同名同版本幂等。** 同一 `dataset + name + version` 重复导入只更新结构，
  历史运行仍指向旧版本。
- **文件缺失不阻断导入**（golden 除外）。查询文件缺失时运行会把该实现记成 `ERROR`，
  不会伪造 PASS。
