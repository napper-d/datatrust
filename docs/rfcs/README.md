# RFC — 契约变更

> 用于 `docs/contracts.md` 中标记为“冻结后修改”的变更。

## 什么时候需要 RFC

- 修改 `QueryExecutor` / `QueryRequest` / `QueryResult` 的字段或语义。
- 修改 `suite.yaml` / `engine.yaml` / `rules.yaml` / `gate.yaml` 的必填字段。
- 修改 REST API 的路径、状态码、错误模型。
- 修改 `Issue` 状态机或 `Lineage` schema。

## 流程

1. 复制下方模板为 `docs/rfcs/RFC-YYYYMMDD-短名.md`。
2. 写清动机、影响范围、迁移方案、回滚方案。
3. M1 批准；涉及多模块需相关 owner 同意。
4. 先改契约与测试，再改实现。
5. PR 标注 `contract-change`，更新 `docs/contracts.md` 与模块 README。

## 模板

```markdown
# RFC-YYYYMMDD · 标题

- 提出人：
- 日期：
- 影响模块：
- 目标版本：

## 动机

## 变更内容

## 兼容性

- [ ] 向后兼容
- [ ] 破坏性变更（需要迁移）

## 迁移方案

## 回滚方案

## 验证

## 决议

- 状态：Draft / Accepted / Rejected
- 批准人：
- 日期：
```
