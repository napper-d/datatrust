import { Check, ChevronDown, Search, SlidersHorizontal, X, SearchX } from 'lucide-react';
import { StatusBadge } from '../components/ui.jsx';
import { useApp } from './context';
export function Tabs({ options, set, value, label }) {
  return (
    <div className="seg" aria-label={label} role="group">
      {Object.entries(options).map(([id, title]) => (
        <button key={id} onClick={() => set(id)} aria-pressed={value === id}>
          {title}
        </button>
      ))}
    </div>
  );
}
export function Tag({ status, children }) {
  if (!['PASS', 'FAIL', 'ERROR', 'BLOCK'].includes(status))
    return <StatusBadge status={status} label={children} />;
  const bad = status !== 'PASS';
  return (
    <span className={'tag ' + (bad ? 'bad' : '')}>
      {bad ? <X /> : <Check />}
      {children || (status === 'ERROR' ? '错误' : bad ? '未通过' : '通过')}
    </span>
  );
}
export function Empty({ title, sub, icon: Icon = SearchX, children }) {
  return (
    <div className="report-empty">
      <Icon size={32} />
      <h3>{title}</h3>
      {sub && <p>{sub}</p>}
      {children}
    </div>
  );
}
export function RunPicker() {
  const { runs, run, selectRun } = useApp();
  if (!run) return null;
  return (
    <label className="pick">
      测试 #{run.runId}
      <ChevronDown size={15} />
      <select aria-label="切换测试记录" value={run.runId} onChange={(e) => selectRun(+e.target.value)}>
        {runs.map((m) => (
          <option value={m.runId} key={m.id}>
            #{m.runId} · {m.suiteName} · {m.startedAt}
          </option>
        ))}
      </select>
    </label>
  );
}
export function ChooseCase() {
  const { active, select, failed, cases, current } = useApp();
  return (
    <label className="pick choose-case">
      <span className="case-id">{active}</span>
      <h3>{current.title}</h3>
      <ChevronDown size={15} />
      <select aria-label="切换用例" value={active} onChange={(e) => select(e.target.value)}>
        {cases.map((c) => (
          <option key={c.id} value={c.id}>
            {c.id} {c.title} {failed(c.id) ? ' · 异常' : ''}
          </option>
        ))}
      </select>
    </label>
  );
}
export function QueryFilter({ query, setQuery, filter, setFilter, filters }) {
  return (
    <div className="row filter">
      <label className="query-search">
        <Search size={16} />
        <input
          aria-label="搜索用例"
          placeholder="搜索用例"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
        />
        {query && (
          <button aria-label="清空" onClick={() => setQuery('')}>
            <X size={14} />
          </button>
        )}
      </label>
      <label className="pick btn">
        <SlidersHorizontal />
        {filter === '全部' ? '筛选' : filter}
        <ChevronDown />
        <select value={filter} aria-label="筛选用例" onChange={(e) => setFilter(e.target.value)}>
          {filters.map((x) => (
            <option key={x}>{x}</option>
          ))}
        </select>
      </label>
    </div>
  );
}
