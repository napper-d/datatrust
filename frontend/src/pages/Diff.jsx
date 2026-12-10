import { useState } from 'react';
import Icon from '../components/Icon.jsx';
import { Badge, Card, PageHead, Segmented, StatusBadge } from '../components/ui.jsx';
import { diff, engines } from '../data/mock.js';

const METRICS = [
  { value: 'versions', label: '版本数' },
  { value: 'products', label: '商品数' },
  { value: 'reviews', label: '评论数' }
];

const FILTERS = [
  { value: 'ALL', label: '全部', count: 10 },
  { value: 'MISMATCH', label: '不一致', count: 3 },
  { value: 'MISSING', label: '缺失', count: 2 },
  { value: 'EXTRA', label: '多出', count: 1 }
];

const FIELD_LABELS = [
  ['versions', '版本数'],
  ['products', '商品数'],
  ['reviews', '评论数'],
  ['year', '年份']
];

const number = new Intl.NumberFormat('en-US');

function valueOf(row, engine, metric) {
  return row[engine]?.[metric];
}

function cellClass(row, engine, metric) {
  const value = valueOf(row, engine, metric);
  if (row[engine] == null) return 'cell-missing';
  if (row.golden == null) return 'cell-extra';
  if (value !== row.golden[metric]) return 'cell-diff';
  return '';
}

export default function Diff({ notify, onNavigate }) {
  const [metric, setMetric] = useState('versions');
  const [filter, setFilter] = useState('ALL');
  const [selectedId, setSelectedId] = useState('EB000L213HD');

  const rows = diff.rows.filter((row) => filter === 'ALL' || row.status === filter);
  const selected = diff.rows.find((row) => row.id === selectedId) ?? null;

  return (
    <div className="page">
      <PageHead
        eyebrow="测试 · 跨引擎比较"
        title={`${diff.caseId} · ${diff.title}`}
        sub={`契约 ${diff.contract.version} · 运行 ${diff.runId} · 关键字 “${diff.keyword}” · 三库归一化后逐行比较`}
        actions={
          <>
            <Badge tone="gray">{diff.contract.version}</Badge>
            <button
              type="button"
              className="btn"
              onClick={() => notify('差异 CSV 已生成（演示）', 'success')}
            >
              <Icon name="download" size={16} />
              导出差异
            </button>
            <button type="button" className="btn primary" onClick={() => onNavigate('findings')}>
              <Icon name="alert" size={16} />
              查看关联发现
            </button>
          </>
        }
      />

      <div className="evidence-source">
        <div className="evidence-source-item">
          <span>契约</span>
          <strong>{diff.contract.version}</strong>
          <small className="mono">{diff.contract.clause}</small>
        </div>
        <div className="evidence-source-item">
          <span>Golden</span>
          <strong className="mono">{diff.contract.golden}</strong>
          <small>{diff.contract.goldenVersion}</small>
        </div>
        <div className="evidence-source-item evidence-source-wide">
          <span>被测实现</span>
          <div className="impl-chips">
            {engines.map((engine) => (
              <span className="impl-chip" key={engine.id}>
                <i className="engine-dot" style={{ background: engine.color }} />
                <span className="mono">{diff.impls[engine.id]}</span>
              </span>
            ))}
          </div>
        </div>
      </div>

      <div className="stat-strip">
        <div className="stat-tile">
          <span>匹配</span>
          <strong className="tone-green-text">{diff.summary.matched}</strong>
          <small>归一化后完全一致</small>
        </div>
        <div className="stat-tile">
          <span>缺失</span>
          <strong className="tone-red-text">{diff.summary.missing}</strong>
          <small>目标引擎无对应行</small>
        </div>
        <div className="stat-tile">
          <span>多出</span>
          <strong className="tone-violet-text">{diff.summary.extra}</strong>
          <small>目标引擎多出的行</small>
        </div>
        <div className="stat-tile">
          <span>值不一致</span>
          <strong className="tone-amber-text">{diff.summary.mismatch}</strong>
          <small>字段值超出容差</small>
        </div>
        <div className="stat-tile stat-tile-muted">
          <span>总行数</span>
          <strong>{diff.summary.total}</strong>
          <small>显示前 10 行</small>
        </div>
      </div>

      <div className="diff-layout">
        <div className="diff-main">
          <Card
            title="比较结果"
            sub="点击行查看字段级差异与根因建议"
            actions={
              <div className="diff-actions">
                <Segmented options={METRICS} value={metric} onChange={setMetric} size="sm" />
                <Segmented options={FILTERS} value={filter} onChange={setFilter} size="sm" />
              </div>
            }
            bodyClass="flush"
          >
            <div className="table-wrap">
              <table className="table diff-table">
                <thead>
                  <tr>
                    <th>实体 / 片名</th>
                    <th className="num">年份</th>
                    <th className="num">PostgreSQL</th>
                    <th className="num">Hive</th>
                    <th className="num">Neo4j</th>
                    <th>状态</th>
                    <th />
                  </tr>
                </thead>
                <tbody>
                  {rows.map((row) => (
                    <tr
                      key={row.id}
                      className={`clickable ${selectedId === row.id ? 'row-selected' : ''}`}
                      onClick={() => setSelectedId(row.id)}
                    >
                      <td>
                        <div className="diff-title">{row.title}</div>
                        <span className="cell-sub mono">{row.id}</span>
                      </td>
                      <td className="num mono">{row.year ?? '—'}</td>
                      {['postgres', 'hive', 'neo4j'].map((engine) => {
                        const value = valueOf(row, engine, metric);
                        return (
                          <td key={engine} className={`num mono ${cellClass(row, engine, metric)}`}>
                            {value == null ? '—' : number.format(value)}
                          </td>
                        );
                      })}
                      <td>
                        <StatusBadge status={row.status} dot={false} />
                      </td>
                      <td className="chevron-cell">
                        <Icon name="chevronRight" size={16} />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div className="table-foot">
              <span>显示 {rows.length} / {diff.summary.total} 行</span>
              <span className="muted">Hive 结果来自 live 执行（单机 Spark 3.5.1）</span>
            </div>
          </Card>

          <Card title="归一化规则" sub="比较前统一应用，避免方言差异造成假阳性">
            <div className="rule-chips">
              {diff.rules.map((rule) => (
                <span className="rule-chip" key={rule}>
                  <Icon name="check" size={13} />
                  {rule}
                </span>
              ))}
            </div>
            <div className="callout">
              <Icon name="spark" size={16} />
              <span>
                数值比较使用绝对容差 1e-3；字符串先 trim 再转小写；行序按契约 <code>order</code>{' '}
                排序后再逐行比较，避免数据库默认排序差异。
              </span>
            </div>
          </Card>
        </div>

        <aside className="diff-side">
          {selected ? (
            <Card
              title="差异详情"
              sub={`${selected.id} · ${selected.title}`}
              actions={<StatusBadge status={selected.status} dot={false} />}
            >
              <div className="field-table">
                <div className="field-table-head">
                  <span>字段</span>
                  <span>PG</span>
                  <span>Hive</span>
                  <span>Neo4j</span>
                </div>
                {FIELD_LABELS.map(([field, label]) => (
                  <div className="field-table-row" key={field}>
                    <span>{label}</span>
                    {['postgres', 'hive', 'neo4j'].map((engine) => {
                      const engineRow = selected[engine];
                      const value = field === 'year' ? selected.year : engineRow?.[field];
                      const differs =
                        engineRow == null ||
                        (field !== 'year' && selected.golden && value !== selected.golden[field]) ||
                        (!selected.golden && value != null);
                      return (
                        <span key={engine} className={`mono ${differs ? 'diff' : ''}`}>
                          {value == null ? '—' : field === 'year' ? value : number.format(value)}
                        </span>
                      );
                    })}
                  </div>
                ))}
              </div>

              <div className="detail-block">
                <span className="detail-label">根因建议</span>
                <p>{selected.note}</p>
              </div>

              <div className="detail-block">
                <span className="detail-label">查询实现</span>
                <div className="impl-list">
                  {engines.map((engine) => (
                    <div className="impl-row" key={engine.id}>
                      <i className="engine-dot" style={{ background: engine.color }} />
                      <span className="mono">{diff.impls[engine.id]}</span>
                    </div>
                  ))}
                </div>
              </div>

              <div className="detail-meta">
                <div>
                  <span>负责人</span>
                  <strong>{selected.owner}</strong>
                </div>
                <div>
                  <span>关联发现</span>
                  {selected.issue ? (
                    <button
                      type="button"
                      className="link-btn"
                      onClick={() => onNavigate('findings')}
                    >
                      {selected.issue}
                      <Icon name="arrowUpRight" size={13} />
                    </button>
                  ) : (
                    <strong className="muted">无</strong>
                  )}
                </div>
              </div>

              <div className="side-actions">
                <button
                  type="button"
                  className="btn"
                  onClick={() => notify(`行键 ${selected.id} 已复制（演示）`, 'info')}
                >
                  <Icon name="file" size={15} />
                  复制行键
                </button>
                <button
                  type="button"
                  className="btn primary"
                  onClick={() => notify('发现草稿已创建，可在测试发现中补充（演示）', 'success')}
                >
                  <Icon name="plus" size={15} />
                  登记发现
                </button>
              </div>
            </Card>
          ) : (
            <Card title="差异详情">
              <p className="muted">选择左侧任意一行查看字段级差异。</p>
            </Card>
          )}
        </aside>
      </div>
    </div>
  );
}
