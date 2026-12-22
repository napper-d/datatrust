import { useEffect, useRef, useState } from 'react';
import { ArrowUpRight, Download, Play } from 'lucide-react';
import { request } from '../api/client.js';

const views = { RESULTS:'结果', DIFF:'差异', RULES:'质量规则', GATE:'Gate', REPORT:'报告' };

export default function AgentPlatform({ panel, locked, onChange, onOpen, refresh }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const polls = useRef(0);
  const { runId, view, pending, confirmation, tables } = panel;
  const path = '/api/agent/platform/runs/' + runId;
  useEffect(() => {
    if (!pending || busy || error || !runId) return;
    let live = true;
    const timer = setTimeout(async () => {
      try {
        const next = await request(path + '?view=' + view);
        if (!live) return;
        onChange(next);
        if (!next.pending) refresh();
        else if (++polls.current >= 160) setError('已暂停刷新，可点击结果重新查看。');
      } catch (e) { if (live) setError(e.message); }
    }, 1500);
    return () => { live = false; clearTimeout(timer); };
  }, [panel, busy, error]);

  async function update(section) {
    setBusy(true);
    setError('');
    polls.current = 0;
    try {
      const next = section ? await request(path + '?view=' + section)
        : await request('/api/agent/platform/confirm/' + confirmation, { method:'POST' });
      onChange(next);
      if (!section || !next.pending) refresh();
    } catch (e) { setError(e.message); }
    finally { setBusy(false); }
  }

  return <section className="ag-platform" aria-label="平台操作">
    {runId && <div className="ag-pt-nav">
      {Object.entries(views).map(([key,label]) => <button key={key} aria-pressed={view === key}
        onClick={() => update(key)} disabled={busy}>{label}</button>)}
      <button onClick={() => onOpen(runId)}>运行 #{runId}<ArrowUpRight size={14}/></button>
      <a href={path+'/report'} download aria-label="下载 JSON 报告" title="下载 JSON 报告"><Download size={16}/></a>
    </div>}
    {pending && !error && <div className="ag-pt-progress" role="status">正在更新运行证据…</div>}
    {tables.filter(t => t.rows.length).map((table,i) =>
      <details key={view+table.title} open={i === 0 && (table.rows.length <= 6 || view === 'RULES')}>
        <summary>{table.title} · {table.rows.length}</summary>
        <div className="ag-pt-data"><table><thead><tr>
          {table.columns.map(h => <th key={h}>{h}</th>)}
        </tr></thead><tbody>
          {table.rows.map((row,j) => <tr key={j}>{row.map((cell,k) =>
            <td key={k} data-status={cell}><span>{cell}</span></td>)}</tr>)}
        </tbody></table></div>
      </details>)}
    {confirmation && <div className="ag-pt-confirm">
      <button disabled={busy || locked} onClick={() => update()}><Play size={14}/>{busy ? '提交中…' : '确认执行'}</button>
      <span>10 分钟内有效</span>
    </div>}
    {error && <p className="ag-fail" role="alert">{error}</p>}
  </section>;
}
