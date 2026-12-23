import { useState } from 'react';
import { Download, Copy, ArrowUpRight } from 'lucide-react';
import { Tabs, Tag } from '../report/Controls';
import { useApp } from '../report/context';
import { downloadJson, nameOf } from '../report/model';

function cell(row, source, column) {
  const data = row[source];
  if (!data) return '—';
  const value = data[column];
  if (value === null) return 'NULL';
  if (typeof value === 'object') return JSON.stringify(value);
  return value === '' ? '""' : String(value ?? '—');
}

export default function Diff({ diff, labels }) {
  const { run, current, active, p, go, notify } = useApp();
  const [filter, setFilter] = useState('all');
  const [field, setField] = useState('');
  const [index, setIndex] = useState(0);
  const { summary = {}, rows = [], key: keys = [], columns = [] } = diff;
  const sources = ['golden', ...current.engines];
  const metrics = columns.filter((c) => !keys.includes(c));
  const column = field || metrics[0] || columns[0];
  const filtered = rows.filter((r) => filter === 'all' || r.status === filter);
  const selected = filtered[index] || filtered[0];
  const issue = p.issues.find((i) => i.caseId === active && i.status !== 'CLOSED');
  const sourceName = (s) => (s === 'golden' ? '参考答案' : nameOf(s));
  const rowKey = (r) =>
    keys.map((k) => r[k] ?? sources.map((s) => r[s]?.[k]).find((v) => v != null) ?? '—').join(' / ') || r.key;
  async function copy() {
    try {
      await navigator.clipboard.writeText(String(selected.key));
      notify('已复制行键', 'success');
    } catch {
      notify('浏览器未允许复制', 'error');
    }
  }
  return (
    <section className="panel differences">
      <div className="panel-head">
        <h3>差异明细</h3>
        <button
          className="link"
          onClick={() =>
            downloadJson(run.id + '-' + active + '-diff.json', { caseId: active, runId: run.runId, diff })
          }
        >
          <Download />
          导出差异
        </button>
      </div>
      <div className="row wrap">
        <Tabs
          label="差异类型"
          value={filter}
          set={(key) => {
            setIndex(0);
            setFilter(key);
          }}
          options={{
            all: '全部',
            MISSING: '缺失 ' + (summary.missing ?? 0),
            EXTRA: '多出 ' + (summary.extra ?? 0),
            MISMATCH: '值不同 ' + (summary.mismatch ?? 0)
          }}
        />
        {column && (
          <select aria-label="对比字段" value={column} onChange={(e) => setField(e.target.value)}>
            {(metrics.length ? metrics : columns).map((c) => (
              <option key={c} value={c}>
                {labels[c] || c}
              </option>
            ))}
          </select>
        )}
      </div>
      <p>
        共比较 {summary.total ?? '—'} 行，匹配 {summary.matched ?? '—'} 行。以下展示 {filtered.length}{' '}
        行差异样本。
      </p>
      {filtered.length > 0 && (
        <div className="ref-table">
          <table>
            <thead>
              <tr>
                <th>{keys.map((k) => labels[k] || k).join(' / ') || '行键'}</th>
                {sources.map((s) => (
                  <th key={s}>{sourceName(s)}</th>
                ))}
                <th>结果</th>
              </tr>
            </thead>
            <tbody>
              {filtered.map((r, i) => (
                <tr key={r.key} className={r === selected ? 'highlight' : ''} onClick={() => setIndex(i)}>
                  <td>
                    <button className="link" onClick={() => setIndex(i)}>
                      {rowKey(r)}
                    </button>
                  </td>
                  {sources.map((s) => (
                    <td key={s}>{cell(r, s, column)}</td>
                  ))}
                  <td>
                    <Tag status={r.status} />
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {selected && (
        <>
          <div className="panel-head">
            <h3>行详情 · {rowKey(selected)}</h3>
            <button className="link" onClick={copy}>
              <Copy />
              复制行键
            </button>
          </div>
          <div className="ref-table">
            <table>
              <thead>
                <tr>
                  <th>字段</th>
                  {sources.map((s) => (
                    <th key={s}>{sourceName(s)}</th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {columns.map((k) => (
                  <tr key={k}>
                    <td>{labels[k] || k}</td>
                    {sources.map((s) => (
                      <td key={s}>{cell(selected, s, k)}</td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {selected.note && <p>{selected.note}</p>}
        </>
      )}
      <details>
        <summary>核对信息</summary>
        <p>
          配置 {run.contractVersion} · {current.golden} · {diff.goldenVersion}
        </p>
        {current.engines.map((e) => (
          <p key={e}>
            {nameOf(e)} ·{' '}
            {diff.unavailable?.[e] ||
              diff.impls?.[e] ||
              'queries/' + e + '/' + active + (e === 'neo4j' ? '.cypher' : '.sql') + '（默认路径）'}
          </p>
        ))}
        {diff.rules?.map((r) => (
          <p key={r}>{r}</p>
        ))}
        {current.owners.length > 0 && <p>负责人 · {current.owners.join('、')}</p>}
      </details>
      <div className="row wrap">
        <button className="link" onClick={() => go(issue ? 'issues/' + issue.issueId : 'issues')}>
          查看关联问题
          <ArrowUpRight />
        </button>
        <button className="btn" onClick={() => go('issues/new')}>
          登记问题
        </button>
      </div>
    </section>
  );
}
