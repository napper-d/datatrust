import { Fragment, useState } from 'react';
import { ChevronDown, ArrowDownRight, ArrowUpRight, ChevronRight, Search } from 'lucide-react';
import { Tag, Tabs, Empty } from './Controls';
import { useApp, useRunResults } from './context';
import { nameOf, ms, color, elapsed, duration, finished, busy, buildGroups } from './model';
import { triggerLabel } from '../data/uiConfig';
import { TrendChart } from '../components/ui';
export function Change({ before, after }) {
  if (!(before > 0) || after == null) return null;
  const slower = after > before;
  return (
    <span className={'tag ' + (slower ? 'slower' : '')}>
      {slower ? <ArrowUpRight /> : after < before ? <ArrowDownRight /> : null}
      {(Math.abs(1 - after / before) * 100).toFixed(1)}%
    </span>
  );
}
function HistoryCharts() {
  const { runs } = useApp();
  const [metric, set] = useState('sum');
  const { selectRun } = useApp();
  const complete = runs.filter((r) => finished(r) && duration(r) != null);
  const entries = complete.length ? complete.filter((r) => r.suiteId === complete[0].suiteId).slice(0, 2) : [];
  const a = useRunResults(entries[0]),
    b = useRunResults(entries[1]);
  if (!entries.length) return null;
  const error = a?.error || b?.error;
  const engines = [...new Set(entries.flatMap((r) => r.engines))];
  const [latest, prior] = entries.map(duration);
  const values = [a, b].map((data) => buildGroups(engines, data?.rows || []).map((g) => g[metric]));
  const maximum = Math.max(...values.flat(), 1);
  return (
    <div className="history-charts">
      <section className="panel trend-card">
        <div className="panel-head">
          <h3>最近完成的测试耗时</h3>
          <span>
            {prior != null
              ? '比上次' + (prior < latest ? '多 ' : '少 ') + Math.abs(prior - latest).toFixed(2) + ' 秒'
              : entries[0].suiteName}
          </span>
        </div>
        <div className="big-number">
          {latest.toFixed(2)}
          <small>秒</small>
          <Change before={prior} after={latest} />
        </div>
        <div className="time-grid">
          {entries.map((m, i) => (
            <button key={m.runId} onClick={() => selectRun(m.runId, true)}>
              <span>测试 #{m.runId}</span>
              <div className="track">
                <i style={{ width: (duration(m) / Math.max(latest, prior, 0.001)) * 100 + '%' }} />
              </div>
              <b>{duration(m).toFixed(2)} s</b>
            </button>
          ))}
        </div>
      </section>
      <section className="panel history-dbs">
        <div className="panel-head">
          <h3>各库查询耗时</h3>
          <Tabs label="统计方法" options={{ sum: '累计', avg: '平均' }} set={set} value={metric} />
        </div>
        <div className="row hist-legend">
          {entries.map((m, i) => (
            <span key={m.runId}>
              <i />
              测试 #{m.runId}
            </span>
          ))}
        </div>
        {error && <small className="red">{error}</small>}
        {engines.map((e, j) => (
          <div key={e} className="hist-pair">
            <span>{nameOf(e)}</span>
            <div>
              {entries.map((m, i) => (
                <div className="row" key={m.runId}>
                  <div className="track">
                    <i style={{ width: (values[i][j] / maximum) * 100 + '%', background: color(e) }} />
                  </div>
                  <small>{ms(values[i][j])}</small>
                </div>
              ))}
            </div>
          </div>
        ))}
      </section>
    </div>
  );
}
function Details({ item }) {
  const { cases, run, openRun, selectRun, compare } = useApp();
  const result = useRunResults(item);
  const rows = (result?.rows || [])
    .filter((q) => q.elapsedMs != null)
    .sort((a, b) => b.elapsedMs - a.elapsedMs)
    .slice(0, 5);
  return (
    <div className="expanded-run">
      <div className="row between wrap">
        <h3>耗时最长的查询</h3>
        <small>
          {triggerLabel(item.trigger)} · {item.suiteName} · {item.contractVersion}
        </small>
        <button className="link" onClick={() => openRun(item.runId)}>
          运行详情
          <ChevronRight />
        </button>
      </div>
      {!rows.length && <p>{result?.error || (result ? '暂无查询耗时' : '正在加载…')}</p>}
      {rows.map((r) => (
        <button
          key={r.id}
          onClick={() => {
            selectRun(item.runId);
            compare(r.caseId);
          }}
          className="slow"
        >
          <small>{r.caseId}</small>
          <span>
            {item.suiteId === run?.suiteId ? cases.find((c) => c.id === r.caseId)?.title : item.suiteName}
          </span>
          <b>{nameOf(r.engine)}</b>
          <div className="track">
            <i
              style={{
                width: (r.elapsedMs / Math.max(rows[0].elapsedMs, 1)) * 100 + '%',
                background: color(r.engine)
              }}
            />
          </div>
          <span>{ms(r.elapsedMs)}</span>
          <ChevronRight size={15} />
        </button>
      ))}
    </div>
  );
}
export default function Records() {
  const { runs, selectRun, run, p } = useApp();
  const [expanded, expand] = useState(null),
    [filter, choose] = useState('all'),
    [query, search] = useState('');
  const [stage, filterStage] = useState('');
  const stages = {
    '': '执行状态',
    PENDING: '待执行',
    RUNNING: '运行中',
    COMPLETED: '已完成',
    FAILED: '执行失败',
    CANCELLED: '已取消'
  };
  const status = (m) => (finished(m) ? m.gate : m.status);
  const filtered = runs.filter(
    (m) =>
      (!stage || m.status === stage) &&
      (filter === 'all' ||
        (filter === 'passed'
          ? status(m) === 'PASS'
          : ['BLOCK', 'WARN', 'FAIL', 'FAILED', 'ERROR'].includes(status(m)))) &&
      [m.id, '#' + m.runId, m.suiteName, m.sutBuild, m.sutCommit, m.startedAt, m.trigger, m.contractVersion]
        .join(' ')
        .toLowerCase()
        .includes(query.trim().toLowerCase())
  );
  return (
    <>
      <HistoryCharts />
      <section className="panel records">
        <div className="panel-head">
          <h3>
            测试历史<small>{filtered.length}</small>
          </h3>
          <label className="query-search">
            <Search size={16} />
            <input
              value={query}
              aria-label="搜索运行记录"
              placeholder="编号、版本或日期"
              onChange={(e) => search(e.target.value)}
            />
          </label>
          <label className="pick btn">
            {stages[stage]}
            <ChevronDown />
            <select aria-label="执行状态" value={stage} onChange={(e) => filterStage(e.target.value)}>
              {Object.entries(stages).map(([id, title]) => (
                <option key={id} value={id}>
                  {title}
                </option>
              ))}
            </select>
          </label>
          <Tabs
            options={{ all: '全部', passed: '通过', failed: '未通过' }}
            value={filter}
            set={choose}
            label="按验收结果筛选"
          />
        </div>
        <div className="history-line case-label">
          <span>测试记录</span>
          <span>验收结果</span>
          <span>用例通过</span>
          <span>查询通过</span>
          <span>总耗时</span>
          <span />
        </div>
        {filtered.map((m) => {
          const total = m.passed + m.failed + m.error;
          return (
            <Fragment key={m.id}>
              <div className={'history-line ' + (m === run ? 'current-run' : '')}>
                <button
                  onClick={() => expand(expanded === m.id ? null : m.id)}
                  aria-expanded={expanded === m.id}
                  className="run-toggle"
                >
                  <span className="launch">
                    <ChevronRight size={16} />
                  </span>
                  <span>
                    <b>
                      测试 #{m.runId} · {m.suiteName}
                    </b>
                    <small>{m.startedAt}</small>
                  </span>
                </button>
                <Tag status={status(m)}>{finished(m) && m.gate === 'PENDING' ? '待验收' : undefined}</Tag>
                <span>
                  {busy(m) ? m.completed + ' / ' + m.cases + ' 已测' : m.passedCases + ' / ' + m.cases}
                </span>
                <div>
                  {busy(m) ? m.passed + ' 条通过' : m.passed + ' / ' + total}
                  <div className="micro">
                    {[m.passed, m.failed, m.error].map(
                      (n, i) =>
                        n > 0 && <i key={i} style={{ flex: n, background: i ? 'var(--red)' : '#70b59d' }} />
                    )}
                  </div>
                </div>
                <span>{elapsed(m)}</span>
                <button className="link" onClick={() => selectRun(m.runId, true)}>
                  查看报告
                  <ArrowUpRight />
                </button>
              </div>
              {expanded === m.id && <Details item={m} />}
            </Fragment>
          );
        })}
        {!filtered.length && <Empty title="没有符合条件的测试" />}
      </section>
      {p.trend.length > 1 && (
        <details className="panel support history-trend">
          <summary>测试通过率趋势</summary>
          <TrendChart data={p.trend} />
        </details>
      )}
    </>
  );
}
