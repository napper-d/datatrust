import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { ArrowDown, ArrowUp, ArrowUpRight, BookOpen, History, SquarePen, Square, Star, Search,
  Database, GitCompareArrows, ChartColumn, X, Sparkles, PanelRightOpen, ShieldCheck } from 'lucide-react';
import { request } from '../api/client.js';
import { dialogue } from '../api/dialogue.js';
import { Answer, Code, CopyButton, Progress, Summary, Schemas, engines, names, running } from './AgentAnswer.jsx';
import { Review, Findings, EvidenceTools, Knowledge } from './AgentReview.jsx';
import Icon from '../components/Icon.jsx';
import AgentPlatform from './AgentPlatform.jsx';
import './agent.css';

const api = (path, data, headers) => request('/api/agent/' + path, data == null ? {} :
  { method: 'POST', body: JSON.stringify(data), headers });
const labels = { year: '年份', month: '月份', entity_count: '作品数', review_count: '评论数',
  avg_rating: '平均分', rating_sum: '评分总和', entity_id: '作品 ID' };
const examples = [
  ['跨库核对', '核对三个库 2000 到 2010 年每年的剧情类作品数量'],
  ['月度统计', '比较三库 2010 年每月的电影评论数、平均评分与评分总和'],
  ['单库检索', '用 PostgreSQL 按年统计片名包含 Harry 的作品数量']
];
const nativeExamples = [
  ['合计校验', '请在三库核对 2000 到 2010 年（含）按作品年份统计不同 entity_id 的作品数，输出 work_year 和 work_count，按年份升序。额外验证年份非空、恰好 11 行，以及各年作品数合计与单独查询的全段去重作品总数相等。'],
  ['导演排名', '请列出 2000 到 2010 年（含）执导不同作品最多的前 10 位导演，包含所有来源，输出 person_id、name、work_count，按作品数降序，同数按 person_id 升序。'],

];
const tabs = ['测试计划', '查询语句', '结果对比', '执行证据'];
// Older demo names carried an internal release label. Keep the stored names intact.
const displayName = title => title?.replace(/^V[12](?:\s*实测)?\s*·\s*/i,'');
const keyFields = ['year', 'month', 'entity_id'];

function Results({ plan, run, ask }) {
  const report = run?.report;
  const main = plan.units.find(u => u.step === 'MAIN');
  const keys = plan.nativeSpec?.keys ?? main.columns.filter(c => keyFields.includes(c));
  const fields = main.columns.filter(c => !keys.includes(c));
  const rows = new Map();
  const totals = {};
  const ranks = new Map();
  for (const unit of report?.results || []) {
    if (unit.error || unit.truncated || unit.source !== 'LIVE') continue;
    if (unit.step === 'TOTAL') { totals[unit.engine] = unit.rows[0]?.[0]; continue; }
    for (const [i, row] of unit.rows.entries()) {
      const key = keys.map(k => String(row[main.columns.indexOf(k)]).trim()).join('|') || '全段';
      if (!rows.has(key)) rows.set(key, {});
      if (!ranks.has(key)) ranks.set(key, {});
      ranks.get(key)[unit.engine] = i + 1;
      rows.get(key)[unit.engine] = fields.map(f => row[main.columns.indexOf(f)]);
    }
  }
  for (const { evidence } of report?.totals || []) {
    if (evidence.source === 'LIVE' && !evidence.error && !evidence.truncated) {
      totals[evidence.engine] = evidence.rows[0]?.[0];
    }
  }
  const list = [...rows.keys()];
  if (!plan.nativeSpec?.ordered) list.sort((a, b) => a.localeCompare(b, 'en', { numeric: true }));
  const summary = [...new Set(plan.units.map(u => u.engine))];
  const detail = plan.intent?.grouping === 'DETAIL' || fields.length === 0;
  const diff = new Set((report?.differentKeys || []).map(k => k || '全段'));
  const differs = key => diff.has(key);
  const diagnosis = report?.diagnosis;
  const ordered = plan.nativeSpec?.ordered ? list : [...list.filter(differs), ...list.filter(k => !differs(k))];
  return <>
    <Findings report={report}/>
    {diagnosis && <div className="ag-status">
      <strong>{diagnosis.year} 年 · 已自动追查作品 ID</strong>
      {diagnosis.results.map(r => <span key={r.engine}>{engines[r.engine]} · {r.error || (r.truncated || r.source !== 'LIVE' ?
        '证据不足' : r.rows.length + ' 个实体')}</span>)}
      <p>差异 ID（至多 20 个）　{diagnosis.differentIds.join('、') || '没有可确认的差异 ID'}</p>
      <small>下钻使用当前数据。仅列出差异，不据此判定哪一库有误。</small>
    </div>}
    <h3>{list.length} {detail ? '个实体' : '组结果'}{list.length > 200 && ' · 仅显示前 200 组'}</h3>
    <div className="ag-table"><table>
      <thead><tr><th>{keys.map(k => labels[k] || k).join(' / ') || '范围'}</th>
        {summary.map(e => <th key={e}>{engines[e]}</th>)}</tr></thead>
      <tbody>{ordered.slice(0, 200).map(k => <tr key={k} className={differs(k) ? 'ag-mismatch' : ''}>
        <td>{k}
          {ask && differs(k) && plan.intent?.domain === 'WORK' && keys[0] === 'year' && !running(run) &&
            <button className="ag-link" onClick={() => ask('下钻 ' + k + ' 年作品 ID 明细')}>查明细</button>}
        </td>
        {summary.map(e => <td key={e}>{plan.nativeSpec?.ordered && ranks.get(k)[e] && <small>第 {ranks.get(k)[e]} 行</small>}{rows.get(k)[e]?.map((n,i) =>
          <div key={i}>{fields.length > 1 && (labels[fields[i]] || fields[i]) + ' '}{n == null ? 'NULL' : typeof n === 'number' ? Number(n.toFixed(6)) : String(n)}</div>)
          ?? '—'}{detail && rows.get(k)[e] && '存在'}</td>)}
      </tr>)}</tbody>
      {Object.keys(totals).length > 0 && <tfoot><tr><td>全段总数</td>
        {summary.map(e => <td key={e}>{totals[e] ?? '—'}</td>)}</tr></tfoot>}
    </table></div>
    <p className="ag-note">仅显示完整现场结果。横线表示未取到对应值。小数最多显示六位，核对使用原始值。</p>
    {report?.checks?.map(c => <div className="ag-line" key={c.label}><span>{c.label}</span>
      <b className={c.matched ? 'ag-ok' : 'ag-fail'}>{c.matched ? '一致' : '差异'}</b></div>)}
  </>;
}

function Workspace({ revision, run, tab, setTab, start, cancel, ask, busy, save, onOpen }) {
  const { plan } = revision;
  const units = plan.units;
  const results = run?.report.results || [];
  const [title, setTitle] = useState(displayName(revision.savedName) || '');
  const [saving, setSaving] = useState(false);
  const count = units.filter(u => u.step === 'MAIN').length;
  return <section className="card ag-work">
    <div className="ag-bar"><strong>{displayName(revision.savedName) || '当前测试'}</strong>
      <div className="ag-buttons">
        <button className="btn" disabled={busy} onClick={() => setSaving(!saving)}>{revision.savedName ? '重命名' : '保存测试'}</button>
        {running(run) ? <button className="btn" onClick={cancel}>取消运行</button> :
          <button className="btn primary" disabled={busy} onClick={start}><Icon name="play" size={16}/>{run ? '重新执行' : '执行计划'}</button>}
      </div>
    </div>
    {saving && <form className="ag-bar" onSubmit={async e => {e.preventDefault(); if (await save(title)) setSaving(false);}}>
      <input placeholder="为这个计划命名" maxLength={100} value={title} onChange={e => setTitle(e.target.value)}/>
      <button className="btn" disabled={!title.trim() || busy}>确认保存</button></form>}
    <div className="ag-tabs">{tabs.map((t,i) => <button key={t} disabled={i > 1 && !run}
      className={tab === i ? 'selected' : ''} onClick={() => setTab(i)}>{t}</button>)}</div>
    <div className="ag-pad" key={tab}>
      {run && <div className="ag-status" role="status">
        <strong>{names[run.status] || run.report.verdict}{run.report.incomplete && ' · 覆盖不完整'}</strong>
        <span>{results.length} / {units.length} 条查询已处理</span>
        {running(run) && run.report.phase && <span>{run.report.phase}</span>}
        {run.report.repairs?.map(r => <span key={r.engine}>{engines[r.engine]} · {r.code} · {r.outcome}。详见执行证据，原计划未覆盖。</span>)}
        {running(run) && <progress max={units.length} value={results.length}/>}
        {run.status === 'DONE' && <small>仅比较现场结果，未核验快照或独立基准。</small>}
        {results.filter(r => r.error || r.truncated || r.source !== 'LIVE').map(r =>
          <small className="ag-fail" key={r.engine+r.step}>{engines[r.engine]} · {r.step}　{r.error || (r.truncated ? '结果被截断' : '非现场数据')}</small>)}
      </div>}
      {tab === 0 && <>
        <h3>统计口径</h3><p>{plan.description}</p>
        <div className="ag-line"><span>计划来源</span><strong>{plan.usage?.model || (plan.planner === 'LLM' ? '模型规划' : '本地解析')}</strong></div>
        {plan.usage && <div className="ag-line"><span>规划耗时 {plan.usage.elapsedMs} ms</span>
          <span>输入 {plan.usage.promptTokens ?? '—'} / 输出 {plan.usage.completionTokens ?? '—'} tokens</span></div>}
        <div className="ag-line"><span>输出</span><strong>{units[0].columns.map(k => labels[k] || k).join(' / ')}</strong></div>
        <div className="ag-line"><span>读取范围</span><strong>{count} 个引擎 · {units.length} 条只读查询</strong></div>
        {units.filter(u => u.step === 'MAIN').map(u => <div key={u.engine} className="ag-line">
          <b>{engines[u.engine]}</b><span>{u.dependencies.join(' · ')}</span></div>)}
        {plan.nativeSpec && <details>
          <summary>现场结构与工具调用</summary>
          {plan.nativeSpec.tools.map(t => <p key={t}>{t}</p>)}
          <Schemas schemas={plan.nativeSpec.schemas}/>
        </details>}
        <Review spec={plan.nativeSpec}/>
        <h3>验证方式</h3>
        {plan.nativeSpec && <p>比较键　{plan.nativeSpec.keys.join(' / ') || '单行汇总'}　·　{plan.nativeSpec.ordered ? '核对行序' : '忽略行序'}　·　最多 500 行</p>}
        {count > 1 && <p>对完整的现场结果进行两两比较，按输出键定位缺失行与数值差异。</p>}
        {units.length > count && <p>独立查询全段总数，核对各库的分组数量之和。</p>}
        {plan.intent?.domain === 'WORK' && plan.intent.grouping === 'YEAR' && count > 1 &&
          <p>发现年度数量差异时，自动追加最多 {count} 条查询，核对首个差异年份的作品 ID。</p>}
        {units.length === 1 && !plan.nativeSpec?.audit?.tests?.length && <p>只执行取数，没有基准或其他引擎可用于验证。</p>}
        <p className="ag-note">{plan.nativeSpec ? '查询使用当前数据。保存后重跑会重新校验结构。' : '不计缺失年份，不补空分组。'}仅执行当前计划，原有套件保持不变。</p>
      </>}
      {tab === 1 && units.map(u => <details key={u.engine+u.step} open={u.step === 'MAIN'}>
        <summary>{engines[u.engine]} · {u.step === 'MAIN' ? '主查询' : '全段总数'}</summary>
        <Code language={u.engine === 'NEO4J' ? 'cypher' : 'sql'} text={u.body}/>{Object.keys(u.params).length > 0 && <code>{JSON.stringify(u.params)}</code>}</details>)}
      {tab === 2 && <Results {...{plan,run,ask}}/>}
      {tab === 3 && run && <>
        <EvidenceTools revision={revision} run={run} onOpen={onOpen} busy={busy || running(run)}/>
        <p>计划编号　{revision.id}<br/>运行编号　{run.id}<br/>提交时间　{new Date(run.createdAt).toLocaleString()}</p>
        {results.map(r => <details key={r.engine+r.step}>
          <summary>{engines[r.engine]} · {r.step} · {r.source || '失败'} · {r.rows.length} 行 · {r.elapsedMs} ms</summary>
          <pre>{JSON.stringify(r, null, 2)}</pre></details>)}
        {run.report.checks?.filter(c => c.diff).map(c => <details key={c.label}><summary>{c.label} · 差异</summary>
          <pre>{JSON.stringify(c.diff, null, 2)}</pre></details>)}
        {run.report.diagnosis && <details><summary>自动下钻语句与原始证据</summary>
          <pre>{JSON.stringify(run.report.diagnosis,null,2)}</pre></details>}
      </>}
    </div>
  </section>;
}


function Drawer({ title, close, children }) {
  const element = useRef(null);
  useEffect(() => {
    const dialog = element.current;
    dialog.showModal();
    return () => dialog.close();
  }, []);
  return <dialog className="ag-drawer" ref={element} aria-label={title} onCancel={close}
    onClick={e => { if (e.target === element.current && e.clientX < element.current.getBoundingClientRect().left) close(); }}>
    <div className="ag-bar ag-title"><strong>{title}</strong><button aria-label="关闭面板" onClick={close}><X/></button></div>
    {children}
  </dialog>;
}

function HistoryList({ plans, select, locked }) {
  const [filter, setFilter] = useState('');
  const [saved, setSaved] = useState(false);
  const matches = plans.filter(p => (!saved || p.savedName) &&
    [p.savedName,p.prompt].join(' ').toLowerCase().includes(filter.trim().toLowerCase()));
  return <div className="ag-history">
    <label><Search size={16}/><input value={filter} onChange={e => setFilter(e.target.value)} placeholder="搜索计划或问题"/></label>
    <div className="ag-tabs">{['全部','已保存'].map((t,i) => <button key={t} className={saved === !!i ? 'selected' : ''}
      onClick={() => setSaved(!!i)}>{t}</button>)}</div>
    {!matches.length && <p>暂无匹配的记录</p>}
    {matches.map(p => <button className="ag-entry" key={p.id} disabled={locked} onClick={() => select(p.id,p.runId)}>
      {p.savedName && <Star size={14}/>}<span>{displayName(p.savedName) || p.prompt}</span>
      <small>{new Date(p.createdAt).toLocaleString()} · {names[p.status] || (p.runId ? '已完成' : '未执行')}</small>
    </button>)}
  </div>;
}

function Mark() {
  return <svg className="ag-mark" viewBox="0 0 80 80" aria-hidden="true">
    <defs>
      <linearGradient id="dt-gradient" x1="0" y1="0" x2="1" y2="1">
        <stop stopColor="#56c8fc"/><stop offset=".54" stopColor="#5159ef"/><stop offset="1" stopColor="#a761f6"/>
      </linearGradient>
    </defs>
    <g fill="url(#dt-gradient)">
      <path d="M37 6 C41 6 39 23 49 32 C57 39 70 38 70 42 C70 46 55 44 46 54 C39 62 41 76 37 76 C33 76 35 61 26 53 C18 45 4 46 4 42 C4 38 18 40 27 31 C35 23 33 6 37 6Z"/>
      <path d="M64 4 Q65 15 76 16 Q65 17 64 28 Q63 17 52 16 Q63 15 64 4"/>
      <path d="M14 58 Q15 65 22 66 Q15 67 14 74 Q13 67 6 66 Q13 65 14 58"/>
    </g>
  </svg>;
}

export default function Agent({onOpen, refreshPlatform, conversation}) {
  const [history, setHistory] = useState({plans:[]});
  const [thread, setThread] = conversation;
  const [prompt, setPrompt] = useState('');
  const [busy, setBusy] = useState(false);
  const [streaming, setStreaming] = useState(false);
  const [error, setError] = useState('');
  const [auto, setAuto] = useState(true);
  const [analysisMode, setAnalysisMode] = useState('AUTO');
  const [panel, setPanel] = useState('');
  const [view, setView] = useState(null);
  const [tab, setTab] = useState(0);
  const [away, setAway] = useState(false);
  const feed = useRef(null);
  const input = useRef(null);
  const follow = useRef(true);
  const controller = useRef(null);
  const [focus, setFocus] = useState(null);
  const latest = thread.findLastIndex(t => t.revision);
  const platformIndex = thread.findLastIndex(t => t.platform);
  const active = thread[focus]?.revision ? focus : latest > platformIndex ? latest : -1;
  const platformRunId = active < 0 ? thread[platformIndex]?.platform.runId : undefined;
  const pending = thread.flatMap((t,index) => running(t.run) ? [{index,id:t.run.id}] : []);
  const tracking = JSON.stringify(pending);
  const {revision, run} = thread[active] || {};
  const locked = busy || pending.length > 0;
  const online = history.mode === 'LLM';
  const empty = thread.length === 0;
  const refresh = () => api('plans').then(setHistory).catch(e => setError(e.message));
  const patch = (index, change) => setThread(items => items.map((t,i) =>
    i === index ? {...t,...(typeof change === 'function' ? change(t) : change)} : t));
  useEffect(() => {
    refresh();
    return () => controller.current?.abort();
  }, []);
  useLayoutEffect(() => {
    const el = input.current;
    el.style.height = 'auto';
    el.style.height = Math.min(180, el.scrollHeight) + 'px';
  }, [prompt, empty]);
  function bottom() {
    follow.current = true;
    setAway(false);
    if (feed.current) feed.current.scrollTop = feed.current.scrollHeight;
  }
  useLayoutEffect(() => { if (follow.current) bottom(); }, [thread, error, prompt]);
  useEffect(() => {
    const tasks = JSON.parse(tracking);
    if (!tasks.length) return;
    let live = true, timer;
    async function poll() {
      const results = await Promise.allSettled(tasks.map(({id}) => api('runs/' + id)));
      if (!live) return;
      let finished = false;
      results.forEach(({value:next},i) => {
        if (!next) return;
        const {index,id} = tasks[i];
        if (!running(next)) finished = true;
        patch(index, t => t.run?.id === id && running(t.run)
          ? {run:next, ended:running(next) ? null : Date.now()} : {});
      });
      setError(results.find(r => r.status === 'rejected')?.reason.message || '');
      if (finished) refresh();
      else timer = setTimeout(poll, 550);
    }
    timer = setTimeout(poll, 300);
    return () => {live = false; clearTimeout(timer);};
  }, [tracking]);

  async function perform(action) {
    if (busy) return false;
    setBusy(true); setError('');
    try { await action(); return true; }
    catch (e) { setError(e.message); return false; }
    finally { setBusy(false); }
  }
  async function execute(rev, index) {
    const result = await api('plans/' + rev.id + '/runs', {}, {'Idempotency-Key':crypto.randomUUID()});
    patch(index, {run:result, ended:running(result) ? null : Date.now()});
    setTab(2);
  }
  function cancel(only) {
    perform(async () => {
      await Promise.all(pending.filter(t => only == null || only === t.index).map(async ({index,id}) => {
        const result = await api('runs/' + id + '/cancel', {});
        patch(index, {run:result, ended:Date.now()});
      }));
      refresh();
    });
  }
  async function saveTest(name) {
    const updated = await api('plans/' + revision.id + '/save',{name});
    patch(active, {revision:updated});
    refresh();
  }
  function open(index, page) {
    setView(index); setTab(page); setPanel('测试详情');
  }
  function focusEvidence(index, evidence, page) {
    setFocus(index);
    patch(index,{revision:evidence.revision, run:evidence.run});
    if (page != null) open(index,page);
    else input.current?.focus({preventScroll:true});
  }
  function ask(text) {
    if (locked || !text.trim()) return;
    const message = text.trim();
    const index = thread.length;
    const abort = new AbortController();
    controller.current = abort;
    setStreaming(true); setPanel(''); bottom();
    if (text === prompt) setPrompt('');
    setThread(prev => [...prev, {prompt:message, text:'', pending:true, started:Date.now(), steps:[]}]);
    requestAnimationFrame(() => input.current?.focus({preventScroll:true}));
    perform(async () => {
      const recent = thread.slice(latest+1).filter(t => ['CHAT','CLARIFY','SCHEMA','PLATFORM'].includes(t.action)).slice(-4)
        .map(t => ({prompt:t.prompt,answer:t.text.slice(0,800)}));
      let draft = '', frame;
      function receive(type, value) {
        if (type === 'step') {
          patch(index, t => ({ steps:[...t.steps,value], writing:false, text:'' }));
          draft = '';
        } else {
          draft += value;
          if (!frame) frame = requestAnimationFrame(() => {
            frame = null;
            patch(index, { text:draft, writing:true });
          });
        }
      }
      let reply;
      try {
        reply = await dialogue({prompt:message, parentId:revision?.id, runId:run?.id, platformRunId, autoExecute:auto, recent,
          analysisMode:online && auto ? analysisMode : undefined},
          abort.signal, receive);
        abort.signal.throwIfAborted();
      } catch (e) {
        patch(index, {pending:false, writing:false, ended:Date.now(), stopped:abort.signal.aborted,
          error:abort.signal.aborted ? '' : e.message});
        return;
      } finally {
        cancelAnimationFrame(frame);
        controller.current = null;
        setStreaming(false);
      }
      if (reply.action === 'ANALYSIS' && reply.evidence?.length) {
        // These runs already finished on the server. Never resubmit them.
        const {revision,run} = reply.evidence.at(-1);
        setFocus(null);
        patch(index,{...reply,revision,run,pending:false,writing:false,ended:Date.now()});
        refresh();
        return;
      }
      if (reply.parts?.length) {
        const parts = reply.parts;
        setFocus(null);
        setThread(items => [...items.slice(0,index), ...parts.map((rev,j) => ({
          ...(j === 0 ? items[index] : {started:Date.now(), steps:[]}),
          part:j+1, total:parts.length, revision:rev, action:'PLAN', text:rev.plan.description,
          pending:false, writing:false, submitting:reply.execute, ended:Date.now()
        }))]);
        if (reply.execute) await Promise.all(parts.map(async (rev,j) => {
          try { await execute(rev,index+j); }
          catch (e) { patch(index+j, {error:e.message}); }
          finally { patch(index+j, {submitting:false}); }
        }));
        refresh();
        return;
      }
      const {action, revision:next} = reply;
      const plan = action === 'RUN' ? revision : next;
      if (plan || reply.platform) setFocus(null);
      patch(index, {...reply, revision:plan, submitting:!!(plan && (action === 'RUN' || reply.execute)),
        pending:false, writing:false, ended:Date.now()});
      if (action === 'SAVE') {
        await saveTest(reply.name);
        patch(index, {text:'已保存“'+displayName(reply.name)+'”。'});
      }
      const page = {STATEMENTS:1, RESULTS:2, EVIDENCE:3}[action];
      if (page && active >= 0) open(active,page);
      if (plan && (action === 'RUN' || reply.execute)) {
        try { await execute(plan,index); }
        finally { patch(index, {submitting:false}); }
      }
      if (plan) refresh();
    });
  }
  function select(id, runId) {
    if (locked) return;
    setFocus(null); setPanel(''); setError(''); setPrompt(''); bottom();
    if (!id) { setView(null); setThread([]); requestAnimationFrame(() => input.current?.focus()); return; }
    perform(async () => {
      const selected = await api('plans/' + id);
      const previous = runId ? await api('runs/' + runId) : null;
      setView(null);
      setThread([{prompt:selected.prompt, action:'PLAN', text:selected.plan.description, revision:selected, run:previous}]);
    });
  }
  const suggestions = online ? [
    [Database, '测试套件', '查看用例与基准', '列出已导入套件、用例、引擎实现、Golden 和质量规则。'],
    [GitCompareArrows, '跨库核对', '按年对比作品数', nativeExamples[0][1]],
    [ChartColumn, '平台验收', '预检整套任务', '准备启动整套正式验收，先给我确认执行范围。']
  ] : examples.map(([name,text],i) => [[GitCompareArrows, ChartColumn, Database][i],name,'',text]);
  const selected = thread[view];
  const old = view !== active;
  const model = online ? (/deepseek/i.test(history.model) ? 'DeepSeek' : history.model) : history.mode ? '本地解析' : '';
  const composer = <form className="ag-compose" onSubmit={e => {e.preventDefault(); ask(prompt);}}>
    <textarea ref={input} rows={empty ? 2 : 1} maxLength={1200} aria-label="输入问题"
      placeholder={empty ? '提问、查数据，或描述你想做的验证…' : '继续提问或调整测试条件…'}
      value={prompt} onChange={e => setPrompt(e.target.value)}
      onKeyDown={e => { if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {e.preventDefault(); ask(prompt);} }}/>
    <div className="ag-bar">
      <label title="自动执行临时查询，平台任务需另行确认">
        <input type="checkbox" role="switch" checked={auto} onChange={e => setAuto(e.target.checked)}/>自动查数</label>
      {online && auto && <select className="ag-mode" aria-label="分析模式" disabled={locked} value={analysisMode}
        title="自动判断是否需要多步分析，或为数据查询指定模式" onChange={e => setAnalysisMode(e.target.value)}>
        <option value="AUTO">智能选择</option><option value="DEEP">多步分析</option><option value="SINGLE">直接查询</option>
      </select>}
      <span className="ag-privacy" title={online ? '按需发送近期对话、授权结构、参考示例与验证摘要给模型' : '本地解析'}>
        <ShieldCheck size={15}/>业务库只读</span>
      {prompt.length > 1050 && <small>{prompt.length}/1200</small>}
      {streaming || pending.length > 0 ? <button key="stop" type="button" className="ag-send stop" disabled={busy && !streaming}
        aria-label={streaming ? '停止生成' : '取消执行'} title={streaming ? '停止生成' : '取消执行'}
        onClick={() => streaming ? controller.current?.abort() : cancel()}><Square fill="currentColor" size={15}/></button> :
        <button key="submit" className="ag-send" disabled={locked || !prompt.trim()} title="发送" aria-label="发送"><ArrowUp size={22}/></button>}
    </div>
  </form>;
  return <div className="agent">
    <div className="ag-top ag-bar">
      <div><h1>DataTrust 助手</h1>{model && <span title={history.model}><i/>{model}</span>}</div>
      <div>
        {revision && <button title="测试详情" aria-label="测试详情" onClick={() => open(active,run ? 2 : 0)}><PanelRightOpen/><span>详情</span></button>}
        <button title="口径库" aria-label="口径库" disabled={locked} onClick={() => setPanel('口径库')}><BookOpen/><span>口径库</span></button>
        <button title="历史记录" aria-label="历史记录" disabled={locked} onClick={() => {refresh();setPanel('历史记录');}}><History/><span>历史记录</span></button>
        <button className="ag-new" title="新对话" aria-label="新对话" disabled={locked} onClick={() => select()}><SquarePen/><span>新对话</span></button>
      </div>
    </div>
    {empty ? <div className="ag-home"><div className="ag-width">
      <Mark/><h2>今天想验证什么？</h2>
      {composer}
      <div className="ag-examples">{suggestions.map(([Glyph,title,desc,text]) =>
        <button key={title} title={text} onClick={() => { setPrompt(text); input.current.focus(); }}>
          <Glyph/><strong>{title}</strong><ArrowUpRight/>{desc && <span>{desc}</span>}</button>)}</div>
    </div></div> : <>
      <div className="ag-feed" ref={feed} onScroll={e => {
        const el = e.currentTarget;
        follow.current = el.scrollHeight - el.scrollTop - el.clientHeight < 55;
        setAway(!follow.current);
      }}>
        <div className="ag-width">{thread.map((t,i) => <article key={i}>
          {t.prompt && <div className="ag-user">{t.prompt}</div>}
          <div className="ag-byline"><Sparkles size={18}/><strong>{t.part ? '回答 '+t.part+' / '+t.total : 'DataTrust 助手'}</strong><Progress turn={t} run={t.action === 'ANALYSIS' ? null : t.run}/></div>
          <div className="ag-response">
            {t.submitting && <span role="status">正在提交查询…</span>}
            {t.text && !t.run && !t.submitting && <Answer text={t.text}/>}
            {t.platform && <AgentPlatform panel={t.platform} locked={locked} refresh={refreshPlatform} onOpen={onOpen}
              onChange={next => patch(i, current => current.platform === t.platform ? {platform:next,text:next.text} : {})}/>}
            {t.schemas && <Schemas schemas={t.schemas}/>}
            {t.action === 'ANALYSIS' && <>
              <p className="ag-direct ag-conclusion">{t.text}</p>
              <details className="ag-more ag-evidence" open={t.evidence.some(e => !e.run.answer?.single || e.run.answer.attention)}>
                <summary>查询依据 · {t.evidence.length} 项</summary>
                {t.evidence.map(e => <section key={e.run.id}>
                  <strong>第 {e.step} 步 · {e.revision.prompt}</strong>
                  <Summary revision={e.revision} run={e.run} locked={locked} open={page => focusEvidence(i,e,page)}/>
                  <div className="ag-actions">
                    <button disabled={locked || (active === i && t.run?.id === e.run.id)}
                      aria-pressed={active === i && t.run?.id === e.run.id} onClick={() => focusEvidence(i,e)}>
                      {active === i && t.run?.id === e.run.id ? '当前追问对象' : '针对这项追问'}</button>
                  </div>
                </section>)}
              </details>
            </>}
            {t.revision && t.action !== 'ANALYSIS' && !t.submitting && <Summary revision={t.revision} run={t.run} locked={locked} open={n => open(i,n)}
              start={active === i ? () => ask('重新执行') : null}/>}
            {t.error && <p role="alert" className="ag-fail">{t.error}</p>}
            {!t.pending && !t.submitting && !running(t.run) && <div className="ag-actions">
              {(t.run?.answer || (t.text && !t.run)) && <CopyButton text={t.action === 'ANALYSIS' ? t.text : t.run?.answer?.text || t.text}/>}
              {t.part && <button disabled={locked || i === active} aria-pressed={i === active}
                onClick={() => {setFocus(i); input.current?.focus({preventScroll:true});}}>
                {i === active ? '当前追问对象' : '针对这项追问'}</button>}
              {(t.error || t.stopped) && <button disabled={locked} onClick={() => ask(t.revision?.prompt || t.prompt)}>重试</button>}
              {i === active && online && t.run?.status === 'DONE' && <button disabled={locked} onClick={() => ask('解释一下刚才的结果')}>{t.action === 'ANALYSIS' ? '解释所选查询' : '解释结果'}</button>}
            </div>}
          </div>
        </article>)}</div>
      </div>
      <div className="ag-foot ag-width">
        {away && <button className="ag-bottom" aria-label="回到底部" onClick={bottom}><ArrowDown size={17}/></button>}
        {composer}
      </div>
    </>}
    {error && !panel && <p className="ag-alert" role="alert">{error}</p>}
    {panel && <Drawer title={panel} close={() => setPanel('')}>
      {error && <p className="ag-alert" role="alert">{error}</p>}
      {panel === '历史记录' ? <HistoryList plans={history.plans} {...{select,locked}}/> :
        panel === '口径库' ? <Knowledge {...{revision,run}} openPlan={select} close={() => setPanel('')}/> :
        selected?.revision && <Workspace key={selected.revision.id} revision={selected.revision} run={selected.run}
          {...{tab,setTab}} cancel={() => cancel(view)} busy={locked || old} ask={old ? null : ask}
          onOpen={id => perform(async () => patch(view,{run:await api('runs/'+id)}))}
          start={() => ask('重新执行')} save={name => perform(() => saveTest(name))}/>}
    </Drawer>}
  </div>;
}
