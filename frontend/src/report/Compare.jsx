import { useState, useEffect } from 'react';
import {
  ChevronRight,
  ChevronLeft,
  ShieldCheck,
  TriangleAlert,
  Plus,
  Sparkles,
  Search,
  ArrowDownRight,
  ArrowUpRight,
  ArrowRight,
  ListFilter
} from 'lucide-react';
import { ms, nice, color, nameOf, caseStatus, problem } from './model';
import { useApp, useRunResults } from './context';
import { Tag, Empty, ChooseCase, Tabs } from './Controls';
import { DatabaseIcon } from './art';
import { getCaseRows, CASE_ROWS_LIMIT } from '../api/client';
import Diff from '../pages/Diff';
const labels = {
  year: '年份',
  entity_count: '作品数',
  review_count: '评论数',
  avg_rating: '平均评分',
  name: '姓名',
  name_zh: '类型',
  period: '月份',
  weekday: '星期',
  display_title: '片名',
  product_count: '商品数',
  version_count: '版本数',
  directed_count: '导演作品数',
  acted_count: '参演数',
  lead_count: '主演数',
  collaboration_count: '合作次数',
  share: '占比',
  runtime_minutes: '时长（分钟）',
  positive_ratio: '好评率',
  positive_count: '好评数',
  v8_class: '类别',
  first_year: '首部年份',
  first_version_count: '首部版本数',
  first_product_count: '首部商品数',
  first_review_count: '首部评论数',
  first_title: '首部片名',
  genres: '类型',
  cast: '演员',
  directors: '导演',
  director_name: '导演',
  actor_name: '演员',
  person1_name: '演员一',
  person2_name: '演员二',
  imdb_title_type: '作品类型'
};
const format = (x, k) =>
  x == null
    ? '—'
    : typeof x !== 'number'
      ? String(x)
      : ['share', 'positive_ratio'].includes(k)
        ? (100 * x).toFixed(2) + '%'
        : k.includes('year')
          ? String(x)
          : nice(x);
function CaseChooser() {
  const { active, failed, select, cases } = useApp();
  const [q, search] = useState(''),
    [only, toggle] = useState(false);
  const list = cases.filter(
    (c) => (!only || failed(c.id)) && (c.id + c.title).toLowerCase().includes(q.trim().toLowerCase())
  );
  return (
    <aside className="panel chooser">
      <div className="panel-head">
        <h3>
          测试用例<small>{list.length}</small>
        </h3>
        <button
          className={'icon ' + (only ? 'on' : '')}
          title="仅看异常"
          aria-pressed={only}
          aria-label="仅看异常"
          onClick={() => toggle(!only)}
        >
          <ListFilter size={16} />
        </button>
      </div>
      <label className="query-search">
        <Search size={15} />
        <input value={q} placeholder="搜索用例" onChange={(e) => search(e.target.value)} />
      </label>
      <div className="case-scroll">
        {list.map(({ id, title }) => (
          <button
            key={id}
            className={id === active ? 'chosen' : ''}
            onClick={() => select(id)}
            aria-pressed={active === id}
          >
            <small>{id}</small>
            <span>{title}</span>
            {failed(id) ? (
              <TriangleAlert size={15} className="red" />
            ) : id === active ? (
              <ChevronRight size={15} />
            ) : null}
          </button>
        ))}
        {!list.length && (
          <Empty icon={Search} title="无匹配用例">
            <button
              className="link"
              onClick={() => {
                toggle(false);
                search('');
              }}
            >
              清除筛选
            </button>
          </Empty>
        )}
      </div>
    </aside>
  );
}

function CompareHead() {
  const { active, matches, current, failed, open, p, prev, go } = useApp();
  const actual = matches(active),
    prior = useRunResults(prev),
    bad = failed(active);
  const rows = current.engines.map(
    (engine) => actual.find((r) => r.engine === engine) || { engine, status: 'PENDING' }
  );
  const status = caseStatus(current, actual);
  const max = Math.max(1, ...rows.map((r) => r.elapsedMs ?? 0));
  return (
    <section className="panel compared">
      <div className="panel-head">
        <div className="row wrap">
          <ChooseCase />
          <Tag status={status}>{status === 'PASS' ? '匹配参考答案' : undefined}</Tag>
        </div>
        {p.suite?.name === 'movie-dw' && (
          <button className="link" onClick={() => open('draft', active)}>
            <Sparkles />用 AI 写查询
          </button>
        )}
      </div>
      {bad && (
        <div className="notice danger">
          <TriangleAlert size={16} />
          {actual
            .filter(problem)
            .map((r) => nameOf(r.engine) + ' · ' + (r.errorMessage || '结果未通过核对'))
            .join('，')}
          <span className="space" />
          <button onClick={() => go('issues/new')}>
            <Plus size={14} />
            登记问题
          </button>
        </div>
      )}
      <div className="comp-grid comp-titles">
        <span>数据库</span>
        <span>返回行数</span>
        <span>查询耗时</span>
        <span>{prior ? '较上次' : '上次耗时'}</span>
        <span>核对结果</span>
      </div>
      {rows.map((r) => {
        const prev = prior?.rows?.find((q) => q.caseId === active && q.engine === r.engine);
        const delta =
          prev?.elapsedMs > 0 && r.elapsedMs != null ? 100 * (r.elapsedMs / prev.elapsedMs - 1) : null;
        const badRow = problem(r);
        return (
          <div className="comp-grid comp-values" key={r.engine}>
            <span className="row">
              <DatabaseIcon e={r.engine} />
              <b>{nameOf(r.engine)}</b>
            </span>
            <span className={badRow ? 'red' : ''}>{r.rowCount == null ? '—' : nice(r.rowCount) + ' 行'}</span>
            <div className="row">
              <div className="track">
                <i style={{ background: color(r.engine), width: (100 * (r.elapsedMs ?? 0)) / max + '%' }} />
              </div>
              <span>{ms(r.elapsedMs)}</span>
            </div>
            <span className={'delta ' + (!delta ? '' : delta < 0 ? 'quicker' : 'slower')}>
              {delta === null ? (
                '—'
              ) : (
                <>
                  {delta < 0 ? <ArrowDownRight /> : delta > 0 ? <ArrowUpRight /> : null}
                  {Math.abs(delta).toFixed(1)}%
                </>
              )}
            </span>
            <Tag status={r.status} />
          </div>
        );
      })}
      <div className="reference-info">
        <ShieldCheck size={15} />
        参考版本 · {[...new Set(actual.map((r) => r.goldenVersion).filter(Boolean))].join(' / ') || '—'}
        <span className="space" />
        <button onClick={() => go('coverage')}>
          查看覆盖
          <ArrowRight size={14} />
        </button>
      </div>
    </section>
  );
}

function Visualization({ data }) {
  const { columns, rows } = data;
  const metrics = columns.filter(
    (k, j) =>
      !['year', 'weekday', 'period'].includes(k) && rows.every((r) => Number.isFinite(r[j]) && r[j] >= 0)
  );
  const [metric, set] = useState(metrics[0]),
    [cursor, point] = useState(rows.length - 1),
    [table, toggle] = useState(false);
  if (!rows.length) return <Empty title="查询返回 0 行" />;
  const index = columns.indexOf(metric),
    linear =
      ['year', 'period', 'weekday'].includes(columns[0]) &&
      rows.every(
        (r, i) =>
          r[0] != null && (columns[0] !== 'year' || Number.isFinite(r[0])) && (!i || r[0] > rows[i - 1][0])
      );
  const scales = rows.map((r) => Number(r[index]) || 0),
    max = Math.max(...scales) || 1;
  const xLabel = (r, i) => {
    if (linear)
      return columns[0] === 'weekday'
        ? '周' + ['', '一', '二', '三', '四', '五', '六', '日'][r[0]]
        : String(r[0]);
    const words = r.filter((x, i) =>
      [
        'name',
        'name_zh',
        'display_title',
        'actor_name',
        'director_name',
        'person1_name',
        'person2_name',
        'v8_class',
        'first_title'
      ].includes(columns[i])
    );
    return words.join(' · ') || String(r.find((x) => typeof x === 'string') || '#' + (data.offset + i + 1));
  };
  const n = rows.length,
    last = n - 1;
  const x = (i) =>
    linear && columns[0] === 'year' && n > 1
      ? ((rows[i][0] - rows[0][0]) / (rows[last][0] - rows[0][0])) * 100
      : (100 * i) / Math.max(last, 1);
  const factor = 10 ** Math.floor(Math.log10(max));
  const cap = metric === 'avg_rating' && max <= 5 ? 5 : Math.ceil(max / factor) * factor;
  const y = (i) => 100 - (scales[i] / cap) * 100;
  const path = scales.map((v, i) => (i ? 'L' : 'M') + x(i) + ' ' + y(i)).join(' ');
  const selected = rows[cursor];
  const val = metric ? format(selected[index], metric) : '';
  const ticks = [
    ...new Set(
      Array.from({ length: Math.min(5, n) }, (_, i) => {
        const ratio = i / (Math.min(5, n) - 1 || 1);
        return columns[0] === 'year'
          ? scales.reduce(
              (best, v, j) => (Math.abs(x(j) - ratio * 100) < Math.abs(x(best) - ratio * 100) ? j : best),
              0
            )
          : Math.round(ratio * last);
      })
    )
  ];
  const locate = (e) => {
    const box = e.currentTarget.getBoundingClientRect(),
      target = ((e.clientX - box.left) / box.width) * 100;
    point(
      scales.reduce((best, v, i) => (Math.abs(x(i) - target) < Math.abs(x(best) - target) ? i : best), 0)
    );
  };
  return (
    <section className="ref-card">
      <div className="panel-head">
        <h3>
          {data.source === 'golden' ? '当前参考答案' : nameOf(data.source) + ' 查询结果'}
          <small>{nice(data.total)} 行</small>
        </h3>
        {n > 1 && metrics.length > 0 && (
          <Tabs
            options={{ chart: '图表', table: '明细' }}
            value={table ? 'table' : 'chart'}
            set={(v) => toggle(v === 'table')}
            label="结果视图"
          />
        )}
      </div>
      {!table && n > 1 && metrics.length > 0 && (
        <>
          <div className="metric-menu">
            {metrics.map((k) => (
              <button key={k} aria-pressed={metric === k} onClick={() => set(k)}>
                {labels[k] || k}
              </button>
            ))}
            <span className="space" />
          </div>
          <div className="selected-value">
            <span>
              {xLabel(selected, cursor)}
              {columns[0] === 'year' ? ' 年' : ''}
            </span>
            <b>{val}</b>
            <div className="space" />
            <button
              aria-label="上一行"
              disabled={cursor <= 0}
              className="icon"
              onClick={() => point(cursor - 1)}
            >
              <ChevronLeft size={16} />
            </button>
            <button
              aria-label="下一行"
              disabled={cursor >= last}
              className="icon"
              onClick={() => point(cursor + 1)}
            >
              <ChevronRight size={16} />
            </button>
          </div>
          {linear ? (
            <div className="series" onPointerMove={locate} onClick={locate}>
              <svg viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
                <defs>
                  <linearGradient id="series-fill" x1="0" y1="0" x2="0" y2="1">
                    <stop stopColor="#4ab490" stopOpacity=".34" />
                    <stop offset="1" stopColor="#4ab490" stopOpacity=".02" />
                  </linearGradient>
                </defs>
                <path d={path + ' L100 100H0Z'} fill="url(#series-fill)" />
                <path
                  d={path}
                  stroke="#188266"
                  strokeWidth="2.6"
                  vectorEffect="non-scaling-stroke"
                  fill="none"
                  strokeLinejoin="round"
                />
              </svg>
              {[0, 0.5, 1].map((f) => (
                <small className="series-axis" key={f} style={{ top: (1 - f) * 100 + '%' }}>
                  {format(cap * f, metric)}
                </small>
              ))}
              {ticks.map((i) => (
                <small key={i} style={{ left: x(i) + '%' }}>
                  {xLabel(rows[i], i)}
                </small>
              ))}
              <div
                className="pin"
                style={{ left: x(cursor) + '%', top: y(cursor) + '%', color: 'var(--color)' }}
              >
                <i />
              </div>
            </div>
          ) : (
            <div className="rank-bars">
              {rows.map((r, i) => (
                <button key={i} className={cursor === i ? 'chosen' : ''} onClick={() => point(i)}>
                  <span title={xLabel(r, i)}>{xLabel(r, i)}</span>
                  <div className="track">
                    <i style={{ width: (scales[i] / max) * 100 + '%' }} />
                  </div>
                  <b>{format(r[index], metric)}</b>
                </button>
              ))}
            </div>
          )}
          <div className="ref-values">
            {columns.map((k, i) => (
              <div key={k}>
                <small>{labels[k] || k}</small>
                <span>{format(selected[i], k)}</span>
              </div>
            ))}
          </div>
        </>
      )}
      {n === 1 && (
        <div className="ref-values singleton">
          {columns.map((k, i) => (
            <div key={k}>
              <small>{labels[k] || k}</small>
              <span>{format(selected[i], k)}</span>
            </div>
          ))}
        </div>
      )}
      {(table || (!metrics.length && n > 1)) && (
        <div className="ref-table">
          <table>
            <thead>
              <tr>
                {columns.map((k) => (
                  <th title={k} key={k}>
                    {labels[k] || k}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {rows.map((r, i) => (
                <tr key={i}>
                  {r.map((v, j) => (
                    <td key={j}>{v == null ? '—' : String(v)}</td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}

function ResultPage({ source, offset, move, record }) {
  const { run, active, matches } = useApp();
  const [data, setData] = useState(null),
    [error, fail] = useState(''),
    [attempt, retry] = useState(0);
  useEffect(() => {
    const ctl = new AbortController();
    getCaseRows(run.runId, active, source, offset, ctl.signal)
      .then((v) => {
        if (!ctl.signal.aborted) setData(v);
      })
      .catch((e) => {
        if (!ctl.signal.aborted) fail(e.message);
      });
    return () => ctl.abort();
  }, [run.runId, active, source, offset, attempt]);
  if (error)
    return (
      <Empty title="未能读取明细" sub={error}>
        <button
          className="link"
          onClick={() => {
            fail('');
            retry(attempt + 1);
          }}
        >
          重试
        </button>
      </Empty>
    );
  if (!data) return <p role="status">正在读取明细…</p>;
  const changed =
    source === 'golden' &&
    matches(active).some((r) => r.goldenVersion && r.goldenVersion !== data.goldenVersion);
  const end = offset + data.rows.length;
  return (
    <>
      {source === 'golden' ? (
        <small>
          当前文件 · {data.goldenVersion || '无版本'}
          {changed && <b className="red"> 与本次测试的参考版本不同</b>}
        </small>
      ) : (
        record?.evidenceSource !== 'LIVE' && <small>数据来源 · {record?.evidenceSource || '未标记'}</small>
      )}
      {data.truncated && <p className="red">本次只保存了部分查询行。</p>}
      <Visualization data={data} />
      {(offset > 0 || end < data.total) && (
        <div className="row wrap pagination">
          <small>
            第 {offset + 1}–{end} 行
          </small>
          <button
            className="btn"
            disabled={!offset}
            onClick={() => move(Math.max(0, offset - CASE_ROWS_LIMIT))}
          >
            上一页
          </button>
          <button className="btn" disabled={end >= data.total} onClick={() => move(end)}>
            下一页
          </button>
        </div>
      )}
    </>
  );
}
function Results() {
  const { matches, active } = useApp();
  const available = matches(active).filter((r) => ['PASS', 'FAIL'].includes(r.status));
  const [choice, set] = useState(null),
    [offset, move] = useState(0);
  const source = choice || available[0]?.engine || 'golden';
  const options = Object.fromEntries([
    ...available.map((r) => [r.engine, nameOf(r.engine)]),
    ['golden', '当前参考答案']
  ]);
  return (
    <section className="panel result-panel">
      <Tabs
        label="数据来源"
        value={source}
        set={(id) => {
          set(id);
          move(0);
        }}
        options={options}
      />
      <ResultPage
        key={source + ':' + offset}
        source={source}
        record={available.find((r) => r.engine === source)}
        offset={offset}
        move={move}
      />
    </section>
  );
}
export default function Compare() {
  const { active, p, run } = useApp();
  const item = p.diffs.find((d) => d.caseId === active);
  return (
    <div className="compare-page">
      <CaseChooser />
      <div className="stack">
        <CompareHead />
        {item && <Diff key={run.id + active} diff={item.diff} labels={labels} />}
        <Results key={run.runId + ':' + active} />
      </div>
    </div>
  );
}
