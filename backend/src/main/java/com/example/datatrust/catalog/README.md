# catalog — 数据源与数据集

> Owner：**M1**（模型与服务）；结构自省由 **M2 / M3 / M4** 各自实现。

## 职责

- `EngineProfile`：引擎名称、类型、语言、连接配置（密码只存环境变量占位符，明文不入库）。
- `Dataset`：数据集名称、版本、`manifest.json` 快照。
- `DataTable` / `DataColumn`：结构快照，供 UI 与规则校验使用。
- 导入 ETL 的 `data/manifest.json`，记录权威行数与哈希。
- 对外提供数据集与引擎的查询服务。

## 不做

- 完整元数据目录（lineage 之外的表级关系浏览）。
- 数据剖析（profiling）、采样预览。
- 任意 SQL 编辑器。

## 契约

- 输入：`packs/movie-dw/engines/*.yaml`、`manifest.json`。
- 输出：`Dataset`、`EngineProfile`、`TableSchema`。
- 结构自省：实现 `executor.spi.SchemaIntrospector`。

## 第一周

- D1：`EngineProfile` / `Dataset` 实体与 Repository。
- D2：`EngineRegistry` 启动时从 `engines/*.yaml` 幂等注册；`GET /api/engines` 读侧。
- D3：manifest 导入器 + `GET /api/datasets/{id}/schema`。
- D4–D5：与 `suite` 联调，B01 端到端所需的数据集元数据。

## DoD

- 能注册 PG / Neo4j / Hive 三个引擎配置（启动自动完成，无需手工 SQL）。
- 能导入 manifest 并在 API 返回数据集版本。
- 配置可读，且不泄露密码。

## 相关

- [架构](../../../../../../../../docs/architecture.md)
- [契约](../../../../../../../../docs/contracts.md)
- [角色分工](../../../../../../../../docs/roles.md)
