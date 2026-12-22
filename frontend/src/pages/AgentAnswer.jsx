import { memo, useEffect, useState } from 'react';
import Markdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import hljs from 'highlight.js/lib/core';
import sql from 'highlight.js/lib/languages/sql';
import { Check, ChevronRight, Copy, Database, CircleAlert, LoaderCircle, ListChecks, Code2, ChartNoAxesColumn, Play, Table2 } from 'lucide-react';

hljs.registerLanguage('sql', sql);
hljs.registerLanguage('cypher', h => ({
  case_insensitive: true,
  keywords: 'match optional where in is null not as and or order by asc desc return with distinct limit skip case when else end then unwind union all call yield',
  contains: [h.QUOTE_STRING_MODE, h.APOS_STRING_MODE, h.C_NUMBER_MODE, h.C_LINE_COMMENT_MODE]
}));
export const engines = { POSTGRES: 'PostgreSQL', HIVE: 'Hive', NEO4J: 'Neo4j' };
export const running = run => ['QUEUED', 'RUNNING'].includes(run?.status);
export const names = { QUEUED: '等待执行', RUNNING: '正在查询', FAILED: '任务失败', CANCELLED: '已取消' };

export function CopyButton({ text }) {
  const [state, setState] = useState('');
  useEffect(() => {
    if (!state) return;
    const timer = setTimeout(() => setState(''), 1800);
    return () => clearTimeout(timer);
  }, [state]);
  return <button className="ag-copy" aria-label={state || '复制'} title={state || '复制'} onClick={async () => {
    try { await navigator.clipboard.writeText(text); setState('已复制'); }
    catch { setState('请手动复制'); }
  }}>{state === '已复制' ? <Check/> : <Copy/>}{state}</button>;
}

export function Code({ language, text }) {
  const known = ['cypher','sql'].includes(language.toLowerCase());
  return <div className="ag-code">
    <div className="ag-bar"><span>{language.toUpperCase()}</span><CopyButton text={text}/></div>
    <pre>{known ? <code dangerouslySetInnerHTML={{ __html: hljs.highlight(text, {language}).value }}/> :
      <code>{text}</code>}</pre>
  </div>;
}
const components = {
  table: ({children}) => <div className="ag-table"><table>{children}</table></div>,
  pre: ({children}) => <Code language={children.props?.className?.replace(/^language-/, '') || 'text'}
    text={String(children.props?.children ?? '').trimEnd()}/>,
  img: () => null,
  a: ({children, href}) => /^https?:\/\//i.test(href) ?
    <a href={href} target="_blank" rel="noopener noreferrer">{children}</a> : <span>{children}</span>
};
const plugins = [remarkGfm];
export const Answer = memo(function Answer({ text }) {
  return <div className="ag-answer"><Markdown skipHtml components={components} remarkPlugins={plugins}>{text}</Markdown></div>;
});

export function Schemas({ schemas }) {
  return <div className="ag-schema">{Object.entries(schemas).map(([key, schema]) =>
    <details key={key}><summary><Database size={15}/> {engines[key]} · {Object.keys(schema.fields).length} 个对象</summary>
      {Object.entries(schema.fields).map(([name, columns]) =>
        <details key={name}><summary>{name} · {Object.keys(columns).length} 个字段</summary>
          {Object.entries(columns).map(([column,type]) => <div className="ag-line" key={column}>
            <code>{column}</code><span>{schema.primaryKeys?.[name]?.includes(column) && '主键 · '}{type}</span>
          </div>)}</details>)}
      <details><summary>完整结构与关系</summary><pre>{JSON.stringify(schema,null,2)}</pre></details>
    </details>)}</div>;
}

export function Progress({ turn, run }) {
  const active = turn.pending || running(run);
  const [now, setNow] = useState(Date.now);
  const [expanded, expand] = useState(null);
  useEffect(() => {
    if (!active) return;
    const timer = setInterval(() => setNow(Date.now()), 500);
    return () => clearInterval(timer);
  }, [active]);
  const steps = [...(turn.steps || [])];
  if (turn.started && run) {
    const results = [...(run.report.results || []), ...(run.report.totals || []).map(t => t.evidence)];
    for (const r of results) {
      steps.push(engines[r.engine] + (r.step === 'MAIN' ? ' 主查询' : ' 合计查询') + (r.error ? '失败' : ' · ' + r.elapsedMs + ' ms'));
    }
    if (run.report.assertions?.length) steps.push('核对 ' + run.report.assertions.length + ' 项断言');
  }
  if (!steps.length && !active) return turn.stopped ? <small>已停止</small> : null;
  const elapsed = Math.max(0, ((turn.ended || now) - turn.started) / 1000);
  const next = turn.revision?.plan.units[run?.report?.results?.length || 0];
  const phase = next && run?.status === 'RUNNING' ? '查询 ' + engines[next.engine] : names[run?.status];
  const current = running(run) ? run.report.phase || phase : turn.writing ? '正在回答' : steps.at(-1) || '连接中';
  const open = expanded ?? (active && !turn.writing && steps.length > 1);
  const past = active && !running(run) && current === steps.at(-1) ? steps.slice(0,-1) : steps;
  const visible = expanded == null && active ? past.slice(-5) : past;
  const label = turn.stopped ? '已停止' : turn.error ? '未完成' : active ? current : '处理过程';
  return <div className="ag-progress">
    <button onClick={() => expand(!open)} aria-expanded={open} aria-label={label + ' · 查看步骤'}>
      {active && <LoaderCircle className="ag-spin" size={15}/>}
      <span role="status">{label}</span>{turn.started && <span>· {elapsed.toFixed(1)} 秒</span>}
      <ChevronRight size={14} style={{transform: open ? 'rotate(90deg)' : ''}}/>
    </button>
    {open && <ol>{visible.map((step,i) => <li key={i}>{step}</li>)}</ol>}
  </div>;
}

function Preview({ result, columns, keys, labels = {} }) {
  const [all, setAll] = useState(false);
  const [table, setTable] = useState(false);
  const rows = result.rows;
  if (!rows.length) return null;
  const metric = columns.findLastIndex((col,i) => !keys.includes(col) && !/(^|_)id$/i.test(col) &&
    rows.every(r => typeof r[i] === 'number' && r[i] >= 0));
  const label = columns.findIndex((col,i) => i !== metric && keys.includes(col));
  const max = Math.max(...rows.map(r => r[metric]));
  const chart = columns.length === 2 && label >= 0 && metric >= 0 && max > 0 && rows.length > 1 && rows.length <= 14 &&
    new Set(rows.map(row => row[label])).size === rows.length && rows.every(r => String(r[label]).length <= 12);
  const bars = chart && !table;
  return <div className="ag-preview">
    <div className="ag-bar"><span>{engines[result.engine]} · {bars ? labels[columns[metric]] || columns[metric] : rows.length > 8 && !all ? '前 8 行' : rows.length + ' 行'}</span>
      {!bars && rows.length > 8 && <button onClick={() => setAll(!all)}>{all ? '收起' : '查看全部 '+rows.length+' 行'}</button>}
      {chart && <button onClick={() => setTable(!table)}>{bars ? <Table2/> : <ChartNoAxesColumn/>}{bars ? '表格' : '图表'}</button>}</div>
    {bars ? <div className="ag-chart">{rows.map((r,i) =>
      <div key={i} title={r[label] + ' · ' + r[metric]}>
        <b>{r[metric]}</b><i style={{height: (r[metric]/max*90) + 'px'}}/><span>{r[label]}</span>
      </div>)}</div> :
      <div className="ag-table"><table><thead><tr>{columns.map(c => <th key={c} title={c}>{labels[c] || c}</th>)}</tr></thead>
        <tbody>{rows.slice(0,all ? rows.length : 8).map((r,i) => <tr key={i}>{r.map((n,j) => <td key={j}>{String(n ?? 'NULL')}</td>)}</tr>)}</tbody>
      </table></div>}
  </div>;
}

export function Summary({ revision, run, open, start, locked }) {
  const { plan } = revision;
  const units = plan.units.filter(u => u.step === 'MAIN');
  const { results = [], checks = [], assertions = [], incomplete, verdict } = run?.report || {};
  const done = run?.status === 'DONE';
  const passed = assertions.filter(a => a.status === 'PASS').length;
  const matched = checks.filter(c => c.matched).length;
  const valid = results.filter(r => r.step === 'MAIN' && !r.error && !r.truncated && r.source === 'LIVE');
  const warning = incomplete || passed < assertions.length || matched < checks.length || valid.length !== units.length;
  const totals = [...results.filter(r => r.step === 'TOTAL'), ...(run?.report.totals || []).map(t => t.evidence)];
  const total = totals[0]?.rows?.[0]?.[0];
  const confirmed = done && !warning && total != null && totals.length === units.length &&
    units.every(u => totals.some(r => r.engine === u.engine && !r.error && !r.truncated &&
      r.source === 'LIVE' && r.rows.length === 1 && r.rows[0][0] === total));
  const verified = done && !warning && (matched > 0 || passed > 0) && valid.some(r => r.rows.length);
  const first = valid[0];
  const columns = units.find(u => u.engine === first?.engine)?.columns;
  if (running(run) && plan.nativeSpec?.display?.verification === false) return null;
  const answer = done && run.answer;
  const compact = answer && !answer.verification && !answer.attention && !warning;
  const preview = done && first && !warning && <Preview key={run.id} result={first} columns={columns}
    labels={answer?.labels} keys={plan.nativeSpec?.keys || ['year','month','entity_id']}/>;
  const report = <section className="ag-report">
    <div className="ag-report-head">
      {done && warning ? <CircleAlert className="ag-warn"/> : verified ? <ListChecks className="ag-ok"/> : <Database/>}
      <strong>{names[run?.status] || verdict || '计划已生成'}{incomplete && ' · 覆盖不完整'}</strong>
      {confirmed && <span className="ag-total">独立总数 {total}</span>}
      {running(run) && <span>{results.length} / {plan.units.length}</span>}
    </div>
    {run && <div className="ag-counts">{units.map(({engine}) => {
      const result = results.find(r => r.step === 'MAIN' && r.engine === engine);
      return <div key={engine}><span>{engines[engine]}</span><b>{!result ? '—' : result.error ? '失败' :
        result.truncated ? '已截断' : result.source !== 'LIVE' ? '非现场' : result.rows.length + ' 行'}</b></div>;
    })}
      {!!checks.length && <div><span>对比一致</span><b>{matched} / {checks.length}</b></div>}
      {!!assertions.length && <div><span>断言通过</span><b>{passed} / {assertions.length}</b></div>}
    </div>}
    {(!compact || answer.single) && preview}
    <div className="ag-actions">
      {done && <button onClick={() => open(2)}><ChartNoAxesColumn/>结果对比</button>}
      <button onClick={() => open(1)}><Code2/>查询语句</button>
      <button onClick={() => open(0)}><ListChecks/>测试计划</button>
      {run && <button onClick={() => open(3)}>执行证据</button>}
      {start && !running(run) && <button disabled={locked} onClick={start}><Play/>{run ? '重新执行' : '执行计划'}</button>}
    </div>
  </section>;
  return <>
    {answer && <p className={answer.attention ? 'ag-direct ag-warn' : 'ag-direct'}>{answer.text}</p>}
    {compact && !answer.single && preview}
    {compact ? <details className="ag-more"><summary>查询详情</summary>{report}</details> : report}
  </>;
}
