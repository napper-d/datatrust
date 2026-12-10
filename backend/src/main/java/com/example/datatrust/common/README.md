# common — 通用类型与工具

> Owner：**M1**

## 职责

- `QueueNames`：JMS 队列名常量。
- 后续：`Crypto`（连接密码加密）、`PageResponse`、`ApiError`、`Hashes`。
- 只放跨模块、无业务语义的代码。

## 约束

- 不依赖 `catalog` / `suite` / `executor` 等业务包。
- 不在这里放“工具类大杂烩”；有明确归属的代码放回对应模块。
- 公共类型变更需要全员评审。

## 相关

- [架构](../../../../../../../../docs/architecture.md)
- [契约](../../../../../../../../docs/contracts.md)
