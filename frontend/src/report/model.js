import { engineMeta } from '../data/uiConfig.js';

export const nameOf = (id) => engineMeta(id).name.replace(' / Spark', '');
export const busy = (run) => run && ['RUNNING', 'PENDING'].includes(run.status);
export const finished = (run) => run?.status === 'COMPLETED';
export const duration = (run) => {
  const delta = Date.parse(run?.finishedAt) - Date.parse(run?.startTime);
  return Number.isFinite(delta) && delta >= 0 ? delta / 1000 : null;
};
export const elapsed = (run) => (duration(run) != null ? duration(run).toFixed(2) + ' 秒' : '—');
export const color = (e) => (['postgres', 'hive', 'neo4j'].includes(e) ? 'var(--' + e + ')' : '#6c8c84');
export const nice = (n) => (n == null ? '—' : n.toLocaleString('zh-CN', { maximumFractionDigits: 6 }));
export const ms = (n) => (n == null ? '—' : n >= 1000 ? (n / 1000).toFixed(2) + ' s' : n + ' ms');
export const cn = {
  UNIQUENESS: '唯一性',
  FOREIGN_KEY: '关联有效性',
  NULL_RATE: '空值比例',
  VALUE_RANGE: '取值范围'
};
export const tiers = { core: '核心', coverage: '扩展', showcase: '场景' };
export const problem = (r) => ['FAIL', 'ERROR', 'BLOCK', 'WARN'].includes(r?.status);
export function caseStatus(c, rows) {
  const blocked = rows.find(problem);
  if (blocked) return blocked.status;
  if (rows.length === 0 || c.engines.some((e) => !rows.find((r) => r.engine === e))) return 'PENDING';
  return rows.find((r) => r.status !== 'PASS')?.status || 'PASS';
}
export function buildGroups(engines, rows, cases = []) {
  return engines.map((e) => {
    const subset = rows.filter((r) => r.engine === e);
    const seen = new Set(subset.map((r) => r.caseId));
    for (const c of cases) {
      if (c.engines.includes(e) && !seen.has(c.id))
        subset.push({ engine: e, caseId: c.id, status: 'PENDING' });
    }
    const timings = subset.map((r) => r.elapsedMs).filter(Number.isFinite);
    const sum = timings.reduce((a, v) => a + v, 0);
    return {
      e,
      subset,
      total: subset.length,
      pass: subset.filter((r) => r.status === 'PASS').length,
      sum: timings.length ? sum : null,
      avg: timings.length ? Math.round(sum / timings.length) : null
    };
  });
}
export function downloadBlob(file, blob) {
  const a = document.createElement('a');
  a.href = URL.createObjectURL(blob);
  a.download = file;
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 30000);
}
export function downloadJson(file, data) {
  downloadBlob(file, new Blob([JSON.stringify(data, null, 2)], { type: 'application/json;charset=utf-8' }));
}
export function verdict(run, gate, rules = []) {
  const waiting = { waiting: true };
  if (busy(run)) return { ...waiting, title: run.status === 'PENDING' ? '测试等待中' : '正在执行测试' };
  if (run.status === 'CANCELLED') return { ...waiting, title: '测试已取消' };
  if (run.status === 'FAILED') return { error: true, title: '测试执行失败' };
  const n = run.failed + run.error;
  if (n) return { error: true, title: '有 ' + n + ' 项查询未通过' };
  if (gate.status === 'PASS' && rules.some((r) => r.status !== 'PASS'))
    return { title: '验收通过，部分规则需关注', waiting: true };
  if (gate.status === 'PASS' && run.cases > 0 && run.passedCases === run.cases)
    return { title: '所有测试均已通过' };
  if (gate.status === 'BLOCK') return { error: true, title: '验收未通过' };
  if (gate.status === 'WARN') return { error: true, title: '验收有告警' };
  return { ...waiting, title: gate.status === 'PENDING' ? '等待验收结果' : '请查看验收详情' };
}
