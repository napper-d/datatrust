import { useState } from 'react';
import {
  ArrowUpRight,
  Check,
  Download,
  ChevronRight,
  Database,
  ShieldCheck,
  X,
  TriangleAlert
} from 'lucide-react';
import { nameOf, tiers, downloadBlob, ms, color, problem, caseStatus, finished } from './model';
import { useApp } from './context';
import { DatabaseIcon } from './art';
import { Tabs, ChooseCase } from './Controls';
const unames = {
  product: '商品',
  review: '评论',
  entity: '作品',
  entity_product: '作品与商品',
  entity_person: '作品与人物',
  person: '人物',
  genre_dim: '类型',
  entity_genre: '作品与类型'
};
function runEngineMap(rows, run) {
  if (!finished(run) || !rows.length) return null;
  const map = new Map();
  for (const row of rows) {
    if (!map.has(row.caseId)) map.set(row.caseId, new Set());
    map.get(row.caseId).add(row.engine);
  }
  return map;
}
function enginesFor(c, map) {
  if (!map) return c.engines;
  const seen = map.get(c.id) || new Set();
  const ordered = c.engines.filter((e) => seen.has(e));
  for (const e of seen) if (!ordered.includes(e)) ordered.push(e);
  return ordered;
}
function MatrixBoard() {
  const { matches, active, select, cases, current, engines, rows, run } = useApp();
  const [filter, set] = useState('all');
  const map = runEngineMap(rows, run);
  const matrix = map ? cases.filter((c) => map.has(c.id)) : cases;
  const range = (key) =>
    matrix.filter((c) => key === 'all' || String(enginesFor(c, map).length) === key);
  const groups = { all: '全部' };
  for (const n of [...new Set(matrix.map((c) => enginesFor(c, map).length))])
    groups[n + 'db'] = n + ' 个库';
  const activeFilter = Object.hasOwn(groups, filter) ? filter : 'all';
  const id = activeFilter.replace('db', '');
  const showAll = activeFilter === 'all' || !range(id).includes(current);
  const shown = showAll ? matrix : range(id);
  const focus = (key) => {
    set(key);
    const next = range(key.replace('db', ''));
    if (next.length && !next.includes(current)) select(next[0].id);
  };
  const colStyle = { '--n': shown.length };
  return (
    <section className="panel grid-panel">
      <div className="panel-head">
        <h3>
          数据库覆盖
          <small>
            {shown.length} 个用例{map ? ' · 按本次运行' : ''}
          </small>
        </h3>
        <Tabs options={groups} value={showAll ? 'all' : activeFilter} set={focus} label="按覆盖范围筛选" />
      </div>
      <div className="cov-scroll">
        <div className="cov-grid" style={colStyle}>
          <div className="cov-row label-row">
            <span />
            {shown.map((c) => (
              <button key={c.id} className={c.id === active ? 'chosen' : ''} onClick={() => select(c.id)}>
                {c.id}
              </button>
            ))}
          </div>
          {engines.map((e) => (
            <div key={e} className="cov-row" style={{ '--hue': color(e) }}>
              <div className="row">
                <DatabaseIcon e={e} />
                <b>{nameOf(e)}</b>
                <small>{shown.filter((c) => enginesFor(c, map).includes(e)).length}</small>
              </div>
              {shown.map((c) => {
                const r = matches(c.id).find((q) => q.engine === e);
                const declared = enginesFor(c, map);
                const waiting = !r && declared.includes(e),
                  skip = r?.status === 'SKIPPED';
                const label =
                  c.id +
                  ' ' +
                  c.title +
                  ' · ' +
                  nameOf(e) +
                  ' · ' +
                  (waiting
                    ? '暂无结果'
                    : skip
                      ? '跳过'
                      : !r
                        ? '未配置'
                        : r.status === 'PASS'
                          ? '通过 · ' + ms(r.elapsedMs)
                          : '未通过');
                return (
                  <button
                    key={c.id}
                    className={
                      'box ' +
                      (waiting || skip ? 'pending' : !r ? 'absent' : r.status === 'PASS' ? 'pass' : 'fail') +
                      (active === c.id ? ' chosen' : '')
                    }
                    aria-label={label}
                    title={label}
                    onClick={() => select(c.id)}
                  >
                    {waiting ? '…' : skip ? '跳' : r ? r.status === 'PASS' ? <Check /> : <X /> : <span />}
                  </button>
                );
              })}
            </div>
          ))}
        </div>
      </div>
      <div className="cov-footer row wrap">
        <span>
          <i className="configured" />
          已配置 {shown.reduce((n, c) => n + enginesFor(c, map).length, 0)} 项
        </span>
        <span>
          <i />
          未配置 {shown.reduce((n, c) => n + engines.length - enginesFor(c, map).length, 0)} 项
        </span>
        <div className="space" />
        <small>
          全部数据库覆盖 {range(String(engines.length)).length} 项 · 单库覆盖 {range('1').length} 项
        </small>
      </div>
    </section>
  );
}
function Lines({ n, flip = false }) {
  const h = Math.max(n * 48, 58);
  return (
    <svg
      className="wires"
      width="100%"
      height={h}
      viewBox={`0 0 100 ${h}`}
      preserveAspectRatio="none"
      style={{ transform: flip ? 'scaleX(-1)' : '' }}
      aria-hidden="true"
    >
      {Array.from({ length: n }, (_, i) => (
        <path
          key={i}
          d={`M0 ${h / 2} C50 ${h / 2},50 ${((i + 0.5) * h) / n},100 ${((i + 0.5) * h) / n}`}
          stroke="#96bfb4"
          vectorEffect="non-scaling-stroke"
          fill="none"
          strokeWidth="1.5"
        />
      ))}
    </svg>
  );
}
function Lineage({ pick }) {
  const { active, matches, compare, failed, current: c, rows, run } = useApp();
  const map = runEngineMap(rows, run);
  const engines = enginesFor(c, map);
  const rr = engines.map(
    (engine) => matches(active).find((r) => r.engine === engine) || { engine, status: 'PENDING' }
  );
  const pass = caseStatus({ ...c, engines }, rr) === 'PASS';
  return (
    <div className="chain">
      <div className="nodes tables">
        {c.tables.map((t) => (
          <button className="node" key={t} onClick={() => pick(t)} title={t + ' · 查看影响'}>
            <Database size={15} />
            {unames[t] || t}
            <ArrowUpRight size={13} />
          </button>
        ))}
      </div>
      <Lines n={c.tables.length} flip />
      <button className="central" onClick={() => compare(active)}>
        <small>
          {active} · {tiers[c.tier] || ''}用例
        </small>
        <b>{c.title}</b>
      </button>
      <Lines n={rr.length} />
      <div className="nodes">
        {rr.map((r) => (
          <button key={r.engine} className="node" onClick={() => compare(active)}>
            <DatabaseIcon e={r.engine} />
            {nameOf(r.engine)}
            <span className="space" />
            {r.status === 'PASS' ? (
              <Check className="ok" size={16} />
            ) : problem(r) ? (
              <X className="red" size={16} />
            ) : (
              '—'
            )}
          </button>
        ))}
      </div>
      <Lines n={rr.length} flip />
      <button className={'verdict ' + (failed(active) ? 'failed' : '')} onClick={() => compare(active)}>
        {failed(active) ? <TriangleAlert /> : pass ? <ShieldCheck /> : null}
        <b>{failed(active) ? '有异常' : pass ? '用例通过' : '未全部完成'}</b>
      </button>
    </div>
  );
}
export default function Coverage() {
  const { active, compare, select, cases, go, p, notify } = useApp();
  const tables = [...new Set(cases.flatMap((c) => c.tables))];
  const [chosen, pick] = useState(null);
  const table = tables.includes(chosen) ? chosen : tables[0];
  const affected = cases.filter((c) => c.tables.includes(table));
  async function save() {
    const diagram = await p.fetchMermaid();
    if (!diagram) {
      notify('关系图暂不可用', 'error');
      return;
    }
    downloadBlob(p.dataset.name + '.mmd', new Blob([diagram], { type: 'text/plain;charset=utf-8' }));
  }
  return (
    <>
      <MatrixBoard />
      <div className="coverage-two">
        <section className="panel chain-panel">
          <div className="panel-head">
            <h3>用例路径</h3>
            <button className="link" onClick={() => compare(active)}>
              查看结果
              <ArrowUpRight />
            </button>
          </div>
          <ChooseCase />
          <Lineage pick={pick} />
          <div className="row chain-actions wrap">
            <button className="btn" onClick={() => go('graph')}>
              完整关系图
              <ChevronRight />
            </button>
            <button className="btn" onClick={save}>
              <Download />
              导出关系图
            </button>
          </div>
        </section>
        <section className="panel impact-card">
          <div className="panel-head">
            <h3>数据表影响</h3>
            <small>{tables.length} 张表</small>
          </div>
          <select aria-label="选择数据表" value={table} onChange={(e) => pick(e.target.value)}>
            {tables.map((t) => (
              <option key={t} value={t}>
                {unames[t] ? unames[t] + ' · ' + t : t}
              </option>
            ))}
          </select>
          <p>
            涉及 <b>{affected.length}</b> 个用例，<b>{affected.reduce((n, c) => n + c.engines.length, 0)}</b>{' '}
            条查询
          </p>
          <div className="impact-cases">
            {affected.map((c) => (
              <button className={c.id === active ? 'chosen' : ''} key={c.id} onClick={() => select(c.id)}>
                <small>{c.id}</small>
                <span>{c.title}</span>
                <ChevronRight size={15} />
              </button>
            ))}
          </div>
        </section>
      </div>
    </>
  );
}
