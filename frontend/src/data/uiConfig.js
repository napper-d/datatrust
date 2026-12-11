// 静态 UI 配置：引擎颜色/名称、触发方式文案。不是业务数据，不来自 API。
export const ENGINES = [
  { id: 'postgres', name: 'PostgreSQL', role: '元数据 + 目标库', color: '#2563eb' },
  { id: 'hive', name: 'Hive / Spark', role: '离线数仓', color: '#d97706' },
  { id: 'neo4j', name: 'Neo4j', role: '图目标库', color: '#059669' }
];

export function engineMeta(id) {
  return ENGINES.find((engine) => engine.id === id) ?? { id, name: id, role: '', color: '#64748b' };
}

export const TRIGGER_LABELS = {
  manual: '人工验收',
  ci: 'CI 触发',
  contract_change: '契约变更'
};

export function triggerLabel(trigger) {
  const key = String(trigger ?? '').toLowerCase();
  return TRIGGER_LABELS[key] ?? trigger ?? '—';
}
