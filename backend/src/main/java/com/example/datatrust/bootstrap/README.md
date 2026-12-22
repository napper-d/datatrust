# bootstrap — 页面一键装载与原生目录选择

> Owner：**M1** ｜ 2026-12-22（P0）

- `BootstrapService`：`plan(packId)` 读取 `packs/<id>/bootstrap.yaml` 返回步骤与默认目录；`start(packId, request)` 校验目录/步骤、同 pack 只允许一个运行中任务（否则 409 `STATE_CONFLICT`），用虚拟线程执行
  `python -X utf8 -B scripts/run_bootstrap.py --pack <id> ...`，合并 stdout/stderr，日志保留尾部 200,000 字符；`job(packId, jobId)` 查询状态（未知 → 404）。
- `NativeDialogService`：Windows 下调 `scripts/native_dialog.ps1` 弹出原生目录/文件选择框并读回结果；`openDirectory` 用系统文件管理器打开目录；非 Windows 返回 400。
- 配置：`datatrust.bootstrap.python / powershell / data-dir / etl-repo / timeout-seconds`（`DATATRUST_PYTHON`、`DATATRUST_POWERSHELL`、`DATATRUST_DATA_DIR`、`DATATRUST_ETL_REPO`）。
- 入口：`web/BootstrapController`（`/api/packs/{id}/bootstrap`）、`web/SystemController`（`/api/system/choose-directory`、`/choose-file`、`/open-directory`）；前端 `PackBootstrap` 组件在 pack 卡片「装载数据」展开区里。
- 装载步骤与 loader 选项见 [`docs/extending.md`](../../../../../../../../docs/extending.md) §3.3；后端必须运行在本机交互式桌面会话中，原生对话框才可见。

## 相关

- [契约](../../../../../../../../docs/contracts.md) §7
- [运行手册](../../../../../../../../docs/runbook.md)
