import { useState } from 'react';
import {
  ChevronRight,
  Check,
  Clock3,
  CalendarDays,
  ArrowRight,
  ArrowUpRight,
  ChevronDown,
  ArrowDown,
  TriangleAlert,
  Search
} from 'lucide-react';
import {
  nameOf,
  elapsed,
  duration,
  color,
  ms,
  nice,
  cn,
  caseStatus,
  problem,
  busy,
  verdict
} from '../report/model';
import { Tag, Empty, QueryFilter, Tabs } from '../report/Controls';
import { useApp } from '../report/context';
import { DatabaseIcon, Terrain } from '../report/art';
import { Change } from '../report/History';
function Cell({ result }) {
  if (problem(result)) return <TriangleAlert size={14} className="red" />;
  return result?.status === 'PASS' ? (
    <Check size={15} />
  ) : (
    <small>{result?.status === 'SKIPPED' ? '跳过' : '…'}</small>
  );
}
function Cover() {
  const { p, run, go, compare, cases, rows, matches } = useApp();
  const statuses = cases.map((c) => caseStatus(c, matches(c.id)));
  const done = statuses.filter((s) => !['PENDING', 'RUNNING'].includes(s)).length;
  const passed = busy(run) ? statuses.filter((s) => s === 'PASS').length : run.passedCases;
  const { gate, ruleRows: rules, diffs } = p;
  const { title, error, waiting } = verdict(run, gate, rules);
  const review = () => (diffs.length ? compare(diffs[0].caseId) : go('rules'));
  const planned = cases.reduce((n, c) => n + c.engines.length, 0);
  const queryTotal = busy(run) ? Math.max(rows.length, planned) : rows.length;
  return (
    <section className={'report-cover ' + (error ? 'error' : waiting ? 'waiting' : '')}>
      <Terrain />
      <div className="cover-copy">
        <div className="row">
          <CalendarDays size={15} />
          {run.startedAt} <i />
          <Clock3 size={15} />
          {elapsed(run)}
        </div>
        <h2>{title}</h2>
        <div className="metrics">
          {[
            [
              passed,
              run.cases,
              '用例通过',
              () => document.getElementById('case-list')?.scrollIntoView({ behavior: 'smooth' })
            ],
            [
              rows.filter((r) => r.status === 'PASS').length,
              queryTotal,
              '查询通过',
              () => go('coverage')
            ],
            [rules.filter((r) => r.status === 'PASS').length, rules.length, '规则通过', () => go('rules')],
            [diffs.length, 0, '差异用例', () => compare(diffs[0]?.caseId || cases[0]?.id)]
          ].map(([v, total, title, click]) => (
            <button onClick={click} key={title}>
              <span>{title}</span>
              <strong>
                {v}
                {total > 0 && <small> / {total}</small>}
              </strong>
            </button>
          ))}
        </div>
      </div>
      <button className="seal" aria-label={diffs.length ? '查看差异' : '查看质量检查'} onClick={review}>
        <svg viewBox="0 0 160 160" aria-hidden="true">
          {Array.from({ length: 80 }, (_, i) => (
            <path
              key={i}
              d={i % 5 ? 'M80 2v9' : 'M80 2v15'}
              stroke="currentColor"
              strokeWidth={i % 5 ? 2 : 2.5}
              transform={`rotate(${i * 4.5} 80 80)`}
            />
          ))}
        </svg>
        <b>{busy(run) ? done : (gate.score ?? '—')}</b>
        <span>{busy(run) ? '已测用例' : '验收评分'}</span>
      </button>
    </section>
  );
}
function Performance() {
  const { matches, rows, compare, engines, cases } = useApp();
  const [key, set] = useState('elapsedMs'),
    [one, solo] = useState(''),
    [hover, focus] = useState('');
  const shown = rows.filter((r) => !one || one === r.engine);
  const peak = Math.max(1, ...shown.map((x) => x[key] ?? 0)),
    quantum = peak < 64 ? 5 : peak < 250 ? 10 : peak < 1300 ? 50 : 250;
  const step = Math.ceil(peak / (4 * quantum)) * quantum;
  const unit = key === 'elapsedMs' ? 'ms' : '行';
  return (
    <section className="panel performance">
      <div className="panel-head">
        <h3>查询表现</h3>
        <Tabs
          label="图表指标"
          options={{ elapsedMs: '查询耗时', rowCount: '返回行数' }}
          set={set}
          value={key}
        />
      </div>
      <div className="row perf-legend">
        {engines.map((e) => (
          <button
            key={e}
            aria-pressed={one === e}
            className={one && one !== e ? 'dim' : ''}
            onClick={() => solo(e === one ? '' : e)}
          >
            <i style={{ background: color(e) }} />
            {nameOf(e)}
          </button>
        ))}
        <span className="space" />
        <small>{unit === 'ms' ? '毫秒' : '行'}</small>
      </div>
      <div className="perf-graph">
        {[0, 1, 2, 3, 4].map((i) => (
          <div key={i} className="axis" style={{ bottom: 25 * i + '%' }}>
            <small>{nice(step * i)}</small>
          </div>
        ))}
        <div className="bars">
          {cases.map(({ id, title }, i) => {
            const vals = matches(id).filter((r) => r[key] != null && (!one || r.engine === one));
            return (
              <button
                key={id}
                aria-label={id + ' ' + title}
                onMouseEnter={() => focus(id)}
                onMouseLeave={() => focus('')}
                onBlur={() => focus('')}
                onFocus={() => focus(id)}
                onClick={() => compare(id)}
              >
                {vals.map((r) => (
                  <i
                    key={r.engine}
                    style={{ height: (r[key] * 25) / step + '%', background: color(r.engine) }}
                  />
                ))}
                <small>{id}</small>
                {hover === id && (
                  <span className={'tip ' + (i > cases.length / 2 ? 'reverse' : '')}>
                    <b>
                      {id} · {title}
                    </b>
                    {vals.length
                      ? vals.map((r) => (
                          <span className="row" key={r.engine}>
                            <i style={{ background: color(r.engine) }} />
                            {nameOf(r.engine)}
                            <span className="space" />
                            {nice(r[key])} {unit}
                          </span>
                        ))
                      : '暂无结果'}
                  </span>
                )}
              </button>
            );
          })}
        </div>
      </div>
    </section>
  );
}
export function DbSummary() {
  const { groups, go, compare, cases } = useApp();
  return (
    <section className="panel db-summary">
      <div className="panel-head">
        <h3>数据库通过情况</h3>
        <button className="link" onClick={() => go('coverage')}>
          查看覆盖
          <ArrowUpRight />
        </button>
      </div>
      <div className="db-list">
        {groups.map(({ e, subset, total, pass }) => (
          <div className="db-line" key={e}>
            <DatabaseIcon e={e} />
            <div>
              <div className="row between">
                <b>{nameOf(e)}</b>
                <span className={subset.some(problem) ? 'red' : ''}>
                  <b>{pass}</b> / {total}
                </span>
              </div>
              <div className="segments">
                {subset.map((r) => (
                  <button
                    key={r.caseId}
                    title={r.caseId + ' · ' + (cases.find((c) => c.id === r.caseId)?.title || '')}
                    aria-label={nameOf(e) + ' ' + r.caseId}
                    style={{
                      background: r.status === 'PASS' ? color(e) : problem(r) ? 'var(--red)' : '#b4c1c1'
                    }}
                    onClick={() => compare(r.caseId)}
                  />
                ))}
              </div>
            </div>
          </div>
        ))}
      </div>
    </section>
  );
}
function TestList() {
  const { matches, failed, compare, engines, cases } = useApp();
  const [query, setQuery] = useState(''),
    [filter, setFilter] = useState('全部'),
    [sort, order] = useState(false);
  const shown = cases.filter(
    (c) =>
      [c.id, c.title, ...c.tables].join(' ').toLowerCase().includes(query.trim().toLowerCase()) &&
      (filter === '全部' ||
        (filter === '仅异常' ? failed(c.id) : c.engines.some((e) => nameOf(e) === filter)))
  );
  const slowest = (c) =>
    matches(c.id).reduce(
      (t, r) => (r.elapsedMs != null && (t == null || r.elapsedMs > t) ? r.elapsedMs : t),
      null
    );
  if (sort) shown.sort((a, b) => slowest(b) - slowest(a));
  return (
    <section className="panel case-list" id="case-list">
      <div className="panel-head">
        <h3>
          测试明细<small>{shown.length}</small>
        </h3>
        <QueryFilter
          filters={['全部', '仅异常', ...engines.map(nameOf)]}
          {...{ query, setQuery, filter, setFilter }}
        />
      </div>
      {!shown.length ? (
        <Empty icon={Search} title="没有匹配的用例">
          <button
            className="link"
            onClick={() => {
              setQuery('');
              setFilter('全部');
            }}
          >
            清除筛选
          </button>
        </Empty>
      ) : (
        <>
          <div className="case-grid case-label">
            <span>测试用例</span>
            <div className="engine-short">
              {engines.map((e) => (
                <span key={e}>{nameOf(e)}</span>
              ))}
            </div>
            <button onClick={() => order(!sort)} className={sort ? 'sorted' : ''}>
              最长耗时{sort ? <ArrowDown size={13} /> : <Chevrons />}
            </button>
            <span>结果</span>
            <span />
          </div>
          {shown.map((c) => {
            const id = c.id,
              t = slowest(c);
            return (
              <div className={'case-grid case-data ' + (failed(id) ? 'warn' : '')} key={id}>
                <button className="row" title="查看用例结果" onClick={() => compare(id)}>
                  <span className="case-id">{id}</span>
                  {c.title}
                </button>
                <div className="engine-short">
                  {engines.map((e) => (
                    <span
                      key={e}
                      className={
                        matches(id).some((r) => r.engine === e && r.status === 'PASS') ? 'present' : ''
                      }
                      title={nameOf(e) + (c.engines.includes(e) ? '' : ' 未配置')}
                      style={{ '--hue': color(e) }}
                    >
                      {!c.engines.includes(e) ? (
                        '—'
                      ) : (
                        <Cell result={matches(id).find((r) => r.engine === e)} />
                      )}
                    </span>
                  ))}
                </div>
                <span>{ms(t)}</span>
                <Tag status={caseStatus(c, matches(id))} />
                <button className="link" onClick={() => compare(id)}>
                  对比 <ChevronRight />
                </button>
              </div>
            );
          })}
        </>
      )}
    </section>
  );
}
function Chevrons() {
  return <ChevronDown size={14} />;
}

const colors = ['#167362', '#66b79d', '#e2ac59', '#99b8de'];
export function RuleComposition() {
  const {
    p: { ruleRows: rules },
    go
  } = useApp();
  if (!rules.length)
    return (
      <section className="panel pie">
        <div className="panel-head">
          <h3>质量检查</h3>
          <button className="link" onClick={() => go('rules')}>
            查看详情
            <ArrowUpRight />
          </button>
        </div>
        <p>暂无规则结果</p>
      </section>
    );
  let end = 0;
  const groups = [...new Set(rules.map((r) => r.ruleType))].map((type, i) => {
    const label = cn[type] || type;
    const start = end,
      n = rules.filter((x) => x.ruleType === type).length;
    end += (n / rules.length) * 100;
    return { label, n, color: colors[i % colors.length], start, end };
  });
  return (
    <section className="panel pie">
      <div className="panel-head">
        <h3>质量检查</h3>
        <button className="link" onClick={() => go('rules')}>
          全部规则
          <ArrowUpRight />
        </button>
      </div>
      <div className="pie-content">
        <div
          className="donut"
          style={{
            background:
              'conic-gradient(' +
              groups
                .map(
                  (g) =>
                    g.color +
                    ' ' +
                    g.start +
                    '% ' +
                    (g.end - 0.7) +
                    '%,var(--card) ' +
                    (g.end - 0.7) +
                    '% ' +
                    g.end +
                    '%'
                )
                .join(',') +
              ')'
          }}
        >
          <strong>
            {rules.length}
            <small>项规则</small>
          </strong>
        </div>
        <div className="pie-list">
          {groups.map((g) => (
            <span key={g.label} className="row">
              <i style={{ background: g.color }} />
              {g.label}
              <span className="space" />
              <b>{g.n}</b>
            </span>
          ))}
        </div>
      </div>
    </section>
  );
}

function Duration() {
  const { run, prev, go } = useApp();
  const s = duration(run),
    p = duration(prev);
  return (
    <section className="panel duration">
      <div className="panel-head">
        <h3>测试耗时</h3>
        <button onClick={() => go('runs')} className="link">
          历史记录
          <ArrowUpRight />
        </button>
      </div>
      <div className="big-number">
        {s?.toFixed(2) ?? '—'}
        <small>秒</small>
        <Change before={p} after={s} />
      </div>
      {[s, p].map(
        (v, i) =>
          v != null && (
            <div key={i} className={'row times ' + (i ? 'previous' : '')}>
              <span>{i ? '上次' : '本次'}</span>
              <div className="track">
                <i style={{ width: (v / Math.max(s, p, 0.001)) * 100 + '%' }} />
              </div>
              <b>{v.toFixed(2)} s</b>
            </div>
          )
      )}
    </section>
  );
}
export default function Report() {
  const { rows, cases, p, compare, failed, openRun, run, go } = useApp();
  const bad = cases.find((c) => failed(c.id));
  const open = p.issues.filter((x) => ['OPEN', 'FIXING'].includes(x.status));
  const live = rows.filter((r) => r.evidenceSource === 'LIVE').length;
  return (
    <>
      <Cover />
      {bad && (
        <button className="alert" onClick={() => compare(bad.id)}>
          <TriangleAlert size={17} />
          {bad.id} {bad.title}
          <span className="space" />
          查看异常
          <ArrowRight size={15} />
        </button>
      )}
      <div className="report-duo">
        <Performance />
        <DbSummary />
      </div>
      <div className="report-duo bottom-grid">
        <TestList />
        <aside className="stack">
          <RuleComposition />
          <Duration />
          <section className="panel quick-links">
            <button onClick={() => openRun(run.runId)}>
              运行详情<span>{rows.length ? live + ' / ' + rows.length + ' 条实测' : '等待查询'}</span>
              <ChevronRight />
            </button>
            <button onClick={() => go('issues')}>
              问题跟踪<span>{open.length} 项待处理</span>
              <ChevronRight />
            </button>
          </section>
        </aside>
      </div>
    </>
  );
}
