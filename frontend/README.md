# frontend — React + Vite UI

> Owner：**M1**（壳、设计系统、数据接线、6 个页面）
> 领域 reviewer：M2（差异口径）、M3（运行/编排状态）、M4（覆盖/血缘数据）
> 代码 owner 只有 M1；reviewer 只审数据形状与业务口径，不改样式。

## 运行

```bash
npm install
npm run dev
```

- 开发地址：<http://localhost:5173>
- `/api` 与 `/actuator` 由 Vite 代理到 `http://localhost:8080`

## 构建

```bash
npm run build
npm run preview
```

## 结构

```text
src/
├─ main.jsx          入口
├─ App.jsx           布局、导航、hash 路由、新建运行弹窗
├─ api/client.js     API 封装（接真实 API 时在这里扩展）
├─ components/       Badge / Card / Drawer / Modal / ScoreRing 等
├─ data/mock.js      UI 契约（真实 API 未接前的事实数据源）
├─ pages/            6 个页面（见 pages/README.md）
└─ styles.css        设计系统
```

## 约定

- 不引入重型 UI 框架；用原生 CSS，避免 3 周内耗在样式上。
- 数据请求集中在 `api/client.js`；页面不直接 `fetch`。
- 不在前端做归一化或比较；以后端结果为准。
- 每个页面必须处理 loading / empty / error 三种状态。
- `data/mock.js` 是 UI 契约：改字段必须同步改 mock 并通知全员。
- `mock.js` 里的行数与差异数字只是演示值，**不代表 golden**；报告与答辩材料只能引用真实运行结果。
- 逐页替换 mock，不要一次性删除。

## 页面优先级

1. 概览、运行（W2）
2. 差异、证据（W2）
3. 发现、覆盖（W3）

## 相关

- [角色分工](../docs/roles.md) §7
- [路线图](../docs/roadmap.md)
- [API 契约](../docs/contracts.md)
