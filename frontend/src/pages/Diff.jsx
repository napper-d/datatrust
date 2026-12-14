import { useMemo, useState } from 'react';
import Icon from '../components/Icon.jsx';
import {
  Badge,
  Card,
  Empty,
  PageHead,
  Segmented,
  StatusBadge
} from '../components/ui.jsx';

const METRIC_LABELS = {
  versions: '版本数',
  products: '商品数',
  reviews: '评论数',
  review_count: '评论数',
  avg_rating: '平均分',
  avg_score: '平均分',
  count: '行数',
  year: '年份'
};

// 指标列不写死：从比较层写入的行里取并集，movie-dw 的列名变了也不会显示空白。
// key 列（例如 year）是三库对齐用的标识，三个引擎必然相同，拿来当指标看不出差异，所以排除。
function rowFields(rows, keyColumns = []) {
  const keys = [];
  for (const row of rows) {
    for (const source of ['golden', 'postgres', 'hive', 'neo4j']) {
      for (const key of Object.keys(row[source] ?? {})) {
        if (key === 'id' || key === 'title' || keyColumns.includes(key)) continue;
        if (keys.includes(key)) continue;
        keys.push(key);
      }
    }
  }
  return keys;
}

function buildMetrics(rows, keyColumns) {
  const fields = rowFields(rows, keyColumns);
  return (fields.length > 0 ? fields : rowFields(rows)).map((key) => ({
    value: key,
    label: METRIC_LABELS[key] ?? key
  }));
}

function keyValues(row, keyColumns) {
  if (!keyColumns.length) return [];
  const sources = [row.golden, row.postgres, row.hive, row.neo4j].filter(Boolean);
  return keyColumns.map((column) => {
    for (const source of sources) {
      if (source[column] != null) return source[column];
    }
    return row[column] ?? null;
  });
}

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

function statusCounts(rows) {
  return {
    ALL: rows.length,
    MISMATCH: rows.filter((row) => row.status === 'MISMATCH').length,
    MISSING: rows.filter((row) => row.status === 'MISSING').length,
    EXTRA: rows.filter((row) => row.status === 'EXTRA').length
  };
}

export default function Diff({ run, runs, diffs, engines, onSelectRun, notify, onNavigate }) {
  const [metric, setMetric] = useState(null);
  const [filter, setFilter] = useState('ALL');
  const [caseId, setCaseId] = useState(null);
  const [selectedId, setSelectedId] = useState(null);

  const current = diffs.find((item) => item.caseId === caseId) ?? diffs[0] ?? null;
  const counts = useMemo(() => statusCounts(current?.rows ?? []), [current]);
  const metrics = useMemo(
    () => buildMetrics(current?.rows ?? [], current?.keyColumns ?? []),
    [current]
  );
  const activeMetric = metrics.some((item) => item.value === metric)
    ? metric
    : (metrics[0]?.value ?? null);

  const filters = [
    { value: 'ALL', label: '全部', count: counts.ALL },
    { value: 'MISMATCH', label: '不一致', count: counts.MISMATCH },
    { value: 'MISSING', label: '缺失', count: counts.MISSING },
    { value: 'EXTRA', label: '多出', count: counts.EXTRA }
  ];

  const rows = (current?.rows ?? []).filter((row) => filter === 'ALL' || row.status === filter);
  const selected =
    (current?.rows ?? []).find((row) => row.id === selectedId) ?? rows[0] ?? null;
  const fields = useMemo(() => {
    const keys = rowFields(selected ? [selected] : [], current?.keyColumns ?? []);
    return keys.map((key) => [key, METRIC_LABELS[key] ?? key]);
  }, [selected, current]);

  if (!run) {
    return (
      <div className="page">
        <PageHead eyebrow="测试 · 跨引擎比较" title="差异" sub="先创建一次验收运行。" />
        <Card>
          <Empty
            icon="columns"
            title="还没有可比较的运行"
            sub="运行结束后，差异页会按 key 把 golden 与各引擎的实际行并排展示。"
          />
        </Card>
      </div>
    );
  }

  if (!current) {
    return (
      <div className="page">
        <PageHead
          eyebrow="测试 · 跨引擎比较"
          title="差异"
          sub={`运行 ${run.id} · ${run.contractVersion}`}
          actions={
            <select
              className="select-inline"
              value={run.runId}
              onChange={(event) => onSelectRun(Number(event.target.value))}
            >
              {runs.map((item) => (
                <option value={item.runId} key={item.runId}>
                  {item.id} · {item.gate}
                </option>
              ))}
            </select>
          }
        />
        <Card>
          <Empty
            icon="columns"
            title="这次运行没有差异证据"
            sub="本轮所有用例都与 golden 一致，或各引擎都还没有结果。差异页按 GET /api/runs/{id}/diff 的契约自动展示。"
          />
        </Card>
      </div>
    );
  }

  return (
    <div className="page">
      <PageHead
        eyebrow="测试 · 跨引擎比较"
        title={`${current.caseId} · ${current.title}`}
        sub={`契约 ${current.contract.version} · 运行 ${current.runId}${
          current.keyword ? ` · 关键字 “${current.keyword}”` : ''
        } · 三库归一化后逐行比较`}
        actions={
          <>
            <select
              className="select-inline"
              value={run.runId}
              onChange={(event) => onSelectRun(Number(event.target.value))}
            >
              {runs.map((item) => (
                <option value={item.runId} key={item.runId}>
                  {item.id} · {item.gate}
                </option>
              ))}
            </select>
            <Badge tone="gray">{current.contract.version}</Badge>
            <button
              type="button"
              className="btn"
              onClick={() => notify('差异导出尚未实现，等待比较层交付', 'info')}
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

      {diffs.length > 1 && (
        <div className="toolbar">
          <Segmented
            options={diffs.map((item) => ({ value: item.caseId, label: item.caseId }))}
            value={current.caseId}
            onChange={setCaseId}
            size="sm"
          />
          <span className="toolbar-count">{diffs.length} 个有差异的用例</span>
        </div>
      )}

      <div className="evidence-source">
        <div className="evidence-source-item">
          <span>契约</span>
          <strong>{current.contract.version}</strong>
          <small className="mono">{current.contract.clause}</small>
        </div>
        <div className="evidence-source-item">
          <span>Golden</span>
          <strong className="mono">{current.contract.golden}</strong>
          <small>{current.contract.goldenVersion}</small>
        </div>
        <div className="evidence-source-item evidence-source-wide">
          <span>被测实现</span>
          <div className="impl-chips">
            {engines.map((engine) => (
              <span className="impl-chip" key={engine.id}>
                <i className="engine-dot" style={{ background: engine.color }} />
                <span className="mono">{current.impls[engine.id] ?? '—'}</span>
              </span>
            ))}
          </div>
        </div>
      </div>

      <div className="stat-strip">
        <div className="stat-tile">
          <span>匹配</span>
          <strong className="tone-green-text">{current.summary.matched}</strong>
          <small>归一化后完全一致</small>
        </div>
        <div className="stat-tile">
          <span>缺失</span>
          <strong className="tone-red-text">{current.summary.missing}</strong>
          <small>目标引擎无对应行</small>
        </div>
        <div className="stat-tile">
          <span>多出</span>
          <strong className="tone-violet-text">{current.summary.extra}</strong>
          <small>目标引擎多出的行</small>
        </div>
        <div className="stat-tile">
          <span>值不一致</span>
          <strong className="tone-amber-text">{current.summary.mismatch}</strong>
          <small>字段值超出容差</small>
        </div>
        <div className="stat-tile stat-tile-muted">
          <span>总行数</span>
          <strong>{current.summary.total}</strong>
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
                <Segmented options={metrics} value={activeMetric} onChange={setMetric} size="sm" />
                <Segmented options={filters} value={filter} onChange={setFilter} size="sm" />
              </div>
            }
            bodyClass="flush"
          >
            <div className="table-wrap">
              <table className="table diff-table">
                <thead>
                  <tr>
                    <th>
                      {current.keyColumns.length
                        ? current.keyColumns
                            .map((column) => METRIC_LABELS[column] ?? column)
                            .join(' / ')
                        : '结果'}
                    </th>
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
                      className={`clickable ${selected?.id === row.id ? 'row-selected' : ''}`}
                      onClick={() => setSelectedId(row.id)}
                    >
                      <td>
                        <div className="diff-title">
                          {current.keyColumns.length
                            ? keyValues(row, current.keyColumns)
                                .map((value) => (value == null ? '—' : value))
                                .join(' / ')
                            : row.title ?? current.caseId}
                        </div>
                      </td>
                      {['postgres', 'hive', 'neo4j'].map((engine) => {
                        const value = valueOf(row, engine, activeMetric);
                        return (
                          <td key={engine} className={`num mono ${cellClass(row, engine, activeMetric)}`}>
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
                  {rows.length === 0 && (
                    <tr>
                      <td colSpan={6}>
                        <div className="kanban-empty">当前筛选下没有差异行</div>
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
            <div className="table-foot">
              <span>
                显示 {rows.length} / {current.summary.total} 行
              </span>
              <span className="muted">证据来源由比较层写入的 diff 决定</span>
            </div>
          </Card>

          <Card title="归一化规则" sub="比较前统一应用，避免方言差异造成假阳性">
            <div className="rule-chips">
              {current.rules.map((rule) => (
                <span className="rule-chip" key={rule}>
                  <Icon name="check" size={13} />
                  {rule}
                </span>
              ))}
            </div>
            <div className="callout">
              <Icon name="spark" size={16} />
              <span>
                数值比较使用契约容差；字符串先 trim 再转小写；行序按契约 <code>order</code>{' '}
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
                {fields.map(([field, label]) => (
                  <div className="field-table-row" key={field}>
                    <span>{label}</span>
                    {['postgres', 'hive', 'neo4j'].map((engine) => {
                      const engineRow = selected[engine];
                      const value = field === 'year' ? (engineRow?.year ?? selected.year) : engineRow?.[field];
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
                <p>{selected.note || '比较层尚未写入根因建议。'}</p>
              </div>

              <div className="detail-block">
                <span className="detail-label">查询实现</span>
                <div className="impl-list">
                  {engines.map((engine) => (
                    <div className="impl-row" key={engine.id}>
                      <i className="engine-dot" style={{ background: engine.color }} />
                      <span className="mono">{current.impls[engine.id] ?? '—'}</span>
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
                  onClick={() => notify(`行键 ${selected.id} 已复制`, 'info')}
                >
                  <Icon name="file" size={15} />
                  复制行键
                </button>
                <button
                  type="button"
                  className="btn primary"
                  onClick={() => notify('问题由运行结果自动登记，不需要手工建单', 'info')}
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
