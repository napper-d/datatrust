import { useEffect, useState } from 'react';
import { request } from '../api/client.js';

const engines = { POSTGRES: 'PostgreSQL', HIVE: 'Hive', NEO4J: 'Neo4j' };
const rules = { MIN: '≥', MAX: '≤', NON_NULL: '非空', ROWS: '行数等于', NON_EMPTY: '结果非空', TOTAL: '分组合计等于独立总数' };
const ruleLabel = rule => [rule.column, rules[rule.kind], rule.value].filter(x => x != null).join(' ');
const status = { PASS: '通过', FAIL: '未通过', SKIP: '缺少证据' };

export function Review({ spec }) {
  if (!spec?.audit) return null;
  const { grain, reason, risks, tests } = spec.audit;
  return <section>
    <h3>口径复核</h3>
    <p>{grain}　{reason}</p>
    {risks.map((risk,i) => <p className="ag-note" key={i}>注意　{risk}</p>)}
    {!!spec.references?.length && <details><summary>参考的已确认口径 · {spec.references.length}</summary>
      {spec.references.map(item => <p key={item.id}>{item.note}</p>)}</details>}
    {!!tests.length && <><h3>执行断言</h3>
      {tests.map((r,i) => <div key={i} className="ag-line">{ruleLabel(r)}
        <span>{r.kind === 'TOTAL' ? '每库追加一条总量查询' : '本地计算'}</span></div>)}</>}
  </section>;
}

export function Findings({ report }) {
  if (!report) return null;
  const { assertions = [], findings = [], drill } = report;
  const passed = assertions.filter(x => x.status === 'PASS').length;
  return <>
    {!!findings.length && <div className="ag-status"><strong>差异分析 · 前 {findings.length} 个键</strong>
      {findings.map(f => <div key={f.key}>{f.key || '汇总'}　{f.type}　{f.fields.join(' / ')}
        <p>{Object.entries(f.positions).map(([e,n]) => engines[e]+' 第 '+n+' 行').join(' · ')}</p></div>)}
      {drill && <><strong>自动下钻 · {drill.key || '汇总'}　{drill.column}</strong><span>{drill.summary}</span>
        {Object.entries(drill.membership).map(([key, list]) => <span key={key}>{key}　见于 {list.map(e => engines[e]).join('、')}</span>)}
        <small>明细按当前数据重查，无法确定哪一库正确。详见执行证据。</small></>}
    </div>}
    {!!assertions.length && <details open={passed !== assertions.length}><summary>断言检查 · {passed} / {assertions.length} 通过</summary>
      {assertions.map((a,i) => <div className="ag-line" key={i}>
        <span>{engines[a.engine]}　{ruleLabel(a.rule)}<br/>{a.observed}
          {!!a.offendingKeys?.length && '　涉及 '+a.offendingKeys.join('、')}</span>
        <b className={a.status === 'PASS' ? 'ag-ok' : 'ag-fail'}>{status[a.status]}</b>
      </div>)}</details>}
  </>;
}

export function EvidenceTools({ revision, run, onOpen, busy }) {
  const [ids, setIds] = useState([]);
  const [error, setError] = useState('');
  useEffect(() => {
    let live = true;
    request('/api/agent/plans/'+revision.id+'/runs').then(list => live && setIds(list))
      .catch(e => live && setError(e.message));
    return () => {live = false;};
  }, [revision.id,run.id]);
  const report = run.report;
  function download() {
    const blob = new Blob([JSON.stringify({revision,run}, null, 2)],{type:'application/json'});
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url; a.download = 'datatrust-'+run.id+'.json'; a.click();
    URL.revokeObjectURL(url);
  }
  return <>
    <div className="ag-buttons">
      <select aria-label="查看此计划的其他运行" value={run.id} disabled={busy || ids.length<2} onChange={e => onOpen(e.target.value)}>
        {ids.map((id,i) => <option key={id} value={id}>{i===0 ? '最新运行' : '历史运行'} · {id.slice(0,8)}</option>)}
      </select>
      <button className="btn" disabled={run.status !== 'DONE'} onClick={download}>导出计划与证据</button>
    </div>
    {error && <p role="alert">{error}</p>}
    {['repairs','totals','drill','assertions','findings'].map((key,i) => report[key] && (key==='drill' || report[key].length>0) ?
      <details key={key}><summary>{['修复前后语句与错误','独立总量查询','差异明细查询','断言明细','差异键'][i]}</summary>
        <pre>{JSON.stringify(report[key],null,2)}</pre></details> : null)}
  </>;
}

export function Knowledge({ revision, run, openPlan, close }) {
  const [entries,setEntries] = useState([]);
  const [note,setNote] = useState('');
  const [message,setMessage] = useState('');
  const [pending,setPending] = useState(true);
  const eligible = revision?.plan.nativeSpec?.audit && run?.status==='DONE' &&
    run.report.verdict==='各库观测结果一致' && !run.report.incomplete && !run.report.repairs?.length;
  async function change(path, options, success) {
    setPending(true);
    try {
      const data = await request('/api/agent/'+path, options);
      setEntries(data);
      setNote(data.find(x => x.runId === run?.id)?.note || '');
      setMessage(success);
    } catch(e) { setMessage(e.message); }
    finally { setPending(false); }
  }
  useEffect(() => { change('knowledge',{},''); }, [run?.id]);
  return <section className="card ag-knowledge">
    <div className="ag-bar"><strong>已确认口径 · {entries.length}</strong><button className="btn" onClick={close}>关闭</button></div>
    <p>仅收录人工确认的跨库测试。以后遇到相关问题且结构匹配时，最多发送两条说明和示例语句给模型。撤回后不再用于新计划。</p>
    {eligible ? <form onSubmit={e => {
      e.preventDefault();
      change('runs/'+run.id+'/knowledge',{method:'POST',body:JSON.stringify({note})},'已记录当前口径。');
    }}>
      <label>当前测试的业务口径<input value={note} maxLength={300} placeholder="例如，导演排名按人员 ID 分组，按作品 ID 去重" onChange={e => setNote(e.target.value)}/></label>
      <button className="btn primary" disabled={!note.trim() || pending}>确认并保存</button>
    </form> : <small>选择通过复核且未改写的跨库一致结果，即可记录口径。</small>}
    {message && <p role="status">{message}</p>}
    {entries.map(item => <div className="ag-line" key={item.id}>
      <span>{item.note}<br/><small>{item.prompt}</small></span>
      <div className="ag-buttons">
        <button className="btn" disabled={pending} onClick={() => {close();openPlan(item.planId,item.runId);}}>查看原始证据</button>
        <button className="btn" disabled={pending} onClick={() => change('knowledge/'+item.id,{method:'DELETE'},'已撤回。')}>撤回</button>
      </div>
    </div>)}
  </section>;
}
