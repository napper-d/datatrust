import { useMemo, useState } from 'react';
import { exportReport } from '../api/client.js';
import Icon from '../components/Icon.jsx';
import {
  Card,
  Drawer,
  Empty,
  Field,
  PageHead,
  Progress,
  Segmented,
  StatusBadge
} from '../components/ui.jsx';
import { triggerLabel } from '../data/uiConfig.js';

const FILTERS = [
  { value: 'ALL', label: '全部' },
  { value: 'COMPLETED', label: '已完成' },
  { value: 'FAILED', label: '执行失败' },
  { value: 'RUNNING', label: '运行中' },
  { value: 'PENDING', label: '待执行' }
];

function engineStats(engines, runRows) {
  return engines.map((engine) => {
    const applicable = runRows.filter((item) => item[engine.id]);
    const failed = applicable.filter((item) => item[engine.id] !== 'PASS').length;
    return { engine, total: applicable.length, failed };
  });
}

function Pipeline({ run }) {
  const steps = [
    { label: '创建运行', detail: `test_run ${run.id.slice(-4)}`, time: '—' },
    { label: 'JMS 入队', detail: 'quality.run.queue', time: '—' },
    { label: '查询执行', detail: `${run.cases} 条用例`, time: '—' },
    { label: '归一化比较', detail: `${run.passed} 实现通过 / ${run.failed} 失败`, time: '—' },
    { label: '问题台账', detail: '自动建单 / 关闭', time: '—' },
    { label: '证据与 Gate', detail: `${run.gate} · 100% 目标`, time: '—' }
  ];

  return (
    <ol className="pipeline">
      {steps.map((step, index) => {
        const state =
          run.status === 'RUNNING' && index > 2
            ? 'pending'
            : index === steps.length - 1
              ? run.gate === 'PASS'
                ? 'done'
                : 'warn'
              : 'done';
        return (
          <li key={step.label} className={`pipeline-step step-${state}`}>
            <span className="pipeline-dot">
              {state === 'done' ? <Icon name="check" size={12} /> : <span />}
            </span>
            <div className="pipeline-main">
              <strong>{step.label}</strong>
              <span>{step.detail}</span>
            </div>
            <span className="pipeline-time mono">{state === 'pending' ? '等待' : step.time}</span>
          </li>
        );
      })}
    </ol>
  );
}

export function RunDrawer({ run, rows, caseCatalog, engines, onClose, notify, onNavigate }) {
  const stats = useMemo(() => engineStats(engines, rows), [engines, rows]);
  const [exporting, setExporting] = useState(null);

  if (!run) return null;

  const handleExport = async (format) => {
    if (!run || exporting) return;
    setExporting(format);
    try {
      const { filename } = await exportReport(run.runId, format);
      notify(`报告已导出：${filename}`, 'success');
    } catch (err) {
      notify(`导出失败：${err.message}`, 'error');
    } finally {
      setExporting(null);
    }
  };

  return (
    <Drawer
      open={Boolean(run)}
      title={run.id}
      sub={`${run.suite} · ${triggerLabel(run.trigger)}`}
      onClose={onClose}
      width={620}
      footer={
        <>
          <button
            type="button"
            className="btn"
            disabled={Boolean(exporting)}
            onClick={() => handleExport('json')}
          >
            <Icon name="download" size={16} />
            {exporting === 'json' ? '导出中…' : '导出 JSON'}
          </button>
          <button
            type="button"
            className="btn"
            disabled={Boolean(exporting)}
            onClick={() => handleExport('md')}
          >
            <Icon name="download" size={16} />
            {exporting === 'md' ? '导出中…' : '导出 Markdown'}
          </button>
          <button
            type="button"
            className="btn primary"
            onClick={() => {
              onClose();
              onNavigate('diff');
            }}
          >
            <Icon name="columns" size={16} />
            查看差异
          </button>
        </>
      }
    >
      <div className="drawer-status">
        <StatusBadge status={run.status} />
        <span className="muted">Gate</span>
        <StatusBadge status={run.gate} dot={false} />
        <span className="drawer-status-spacer" />
        <span className="mono muted">{run.contractVersion}</span>
      </div>

      <div className="meta-grid">
        <Field label="契约版本">{run.contractVersion}</Field>
        <Field label="被测构建">{run.sutBuild}</Field>
        <Field label="触发方式">{triggerLabel(run.trigger)}</Field>
        <Field label="开始时间">{run.startedAt}</Field>
        <Field label="耗时">{run.duration}</Field>
        <Field label="用例">
          {run.passedCases} 通过 / {run.failedCases} 失败
          {run.errorCases ? ` / ${run.errorCases} 错误` : ''}
        </Field>
        <Field label="实现项">
          {run.passed} 通过 / {run.failed} 失败
          {run.error ? ` / ${run.error} 错误` : ''}
        </Field>
      </div>

      <h3 className="section-label">执行流水线</h3>
      <Pipeline run={run} />

      <h3 className="section-label">引擎结果</h3>
      <div className="engine-result-grid">
        {stats.map(({ engine, total, failed }) => (
          <div className="engine-result" key={engine.id}>
            <div className="engine-result-head">
              <span className="engine-dot" style={{ background: engine.color }} />
              <strong>{engine.name}</strong>
              <StatusBadge status={engine.mode} dot={false} />
            </div>
            <div className="engine-result-value">
              {total - failed}
              <span>/{total}</span>
            </div>
            <Progress
              value={total ? ((total - failed) / total) * 100 : 0}
              tone={failed ? 'amber' : 'green'}
            />
            <span className="muted">
              {total === 0 ? '本轮未执行' : failed ? `${failed} 条失败` : '全部通过'}
            </span>
          </div>
        ))}
      </div>

      <h3 className="section-label">用例明细</h3>
      {rows.length === 0 ? (
        <Empty
          icon="columns"
          title="还没有结果"
          sub="编排器执行完成后，这里会出现每个用例在每个引擎上的结果。"
        />
      ) : (
        <div className="table-wrap">
          <table className="table table-compact">
            <thead>
              <tr>
                <th>用例</th>
                <th>PostgreSQL</th>
                <th>Hive</th>
                <th>Neo4j</th>
                <th>行数</th>
                <th>耗时</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((item) => (
                <tr key={item.id}>
                  <td>
                    <div className="case-id">
                      <span className="mono">{item.id}</span>
                      <span>{caseCatalog.find((entry) => entry.id === item.id)?.title}</span>
                    </div>
                  </td>
                  {['postgres', 'hive', 'neo4j'].map((engine) => (
                    <td key={engine}>
                      {item[engine] ? (
                        <StatusBadge status={item[engine]} dot={false} />
                      ) : (
                        <span className="muted">—</span>
                      )}
                    </td>
                  ))}
                  <td className="mono">{item.rows}</td>
                  <td className="mono muted">{item.ms} ms</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </Drawer>
  );
}

export default function Runs({
  runs,
  caseCatalog,
  engines,
  runRows,
  selectedRun,
  drawerOpen,
  onSelectRun,
  onCloseRun,
  onRefresh,
  notify,
  onNavigate
}) {
  const [filter, setFilter] = useState('ALL');
  const [query, setQuery] = useState('');

  const filtered = runs.filter((run) => {
    const matchStatus = filter === 'ALL' || run.status === filter;
    const text = `${run.id} ${run.suite} ${run.contractVersion} ${run.sutBuild}`.toLowerCase();
    return matchStatus && text.includes(query.toLowerCase());
  });

  const selected = drawerOpen ? selectedRun : null;
  const selectedRows = selected ? runRows : [];

  return (
    <div className="page">
      <PageHead
        eyebrow="测试"
        title="验收运行"
        sub="每次运行绑定契约版本与被测构建；异步执行后产出差异、证据与 Gate 结论。"
        actions={
          <button type="button" className="btn" onClick={onRefresh}>
            <Icon name="refresh" size={16} />
            刷新
          </button>
        }
      />

      <div className="toolbar">
        <Segmented options={FILTERS} value={filter} onChange={setFilter} />
        <div className="search">
          <Icon name="search" size={16} />
          <input
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            placeholder="搜索运行 ID、套件、契约或构建"
            aria-label="搜索运行"
          />
        </div>
        <span className="toolbar-count">{filtered.length} 次运行</span>
      </div>

      <Card bodyClass="flush">
        {runs.length === 0 ? (
          <Empty
            icon="play"
            title="还没有验收运行"
            sub="点击右上角“新建运行”创建第一次验收。"
          />
        ) : filtered.length === 0 ? (
          <Empty icon="search" title="没有匹配的运行" sub="调整筛选条件或搜索关键字。" />
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>运行</th>
                  <th>触发 / 契约</th>
                  <th>被测构建</th>
                  <th>引擎</th>
                  <th>用例</th>
                  <th>耗时</th>
                  <th>Gate</th>
                  <th>开始时间</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {filtered.map((run) => (
                  <tr
                    key={run.id}
                    className="clickable"
                    onClick={() => onSelectRun(run.runId)}
                  >
                    <td>
                      <div className="cell-main">
                        <StatusBadge status={run.status} />
                        <span className="mono">{run.id}</span>
                      </div>
                      <span className="cell-sub mono">
                        {run.suite.split(' / ')[1] ?? run.suiteName}
                      </span>
                    </td>
                    <td>
                      <div className="cell-main">{triggerLabel(run.trigger)}</div>
                      <span className="cell-sub mono">{run.contractVersion}</span>
                    </td>
                    <td>
                      <div className="cell-main mono">{run.sutBuild}</div>
                      <span className="cell-sub mono">{run.sutCommit}</span>
                    </td>
                    <td>
                      <div className="engine-dots">
                        {engines.map((engine) => (
                          <span
                            key={engine.id}
                            className={`engine-dot ${run.engines.includes(engine.id) ? '' : 'off'}`}
                            style={{
                              background: run.engines.includes(engine.id)
                                ? engine.color
                                : undefined
                            }}
                            title={`${engine.name}${
                              run.engines.includes(engine.id) ? '' : '（未使用）'
                            }`}
                          />
                        ))}
                      </div>
                    </td>
                    <td>
                      <div className="case-cell">
                        <span>
                          {run.completed}/{run.cases}
                        </span>
                        <Progress
                          value={run.cases ? (run.completed / run.cases) * 100 : 0}
                          tone={run.failedCases || run.failed ? 'amber' : 'green'}
                        />
                      </div>
                    </td>
                    <td className="mono nowrap">{run.duration}</td>
                    <td>
                      <StatusBadge status={run.gate} dot={false} />
                    </td>
                    <td className="muted mono nowrap">{run.startedAt}</td>
                    <td className="chevron-cell">
                      <Icon name="chevronRight" size={16} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <RunDrawer
        run={selected}
        rows={selectedRows}
        caseCatalog={caseCatalog}
        engines={engines}
        onClose={onCloseRun}
        notify={notify}
        onNavigate={onNavigate}
      />
    </div>
  );
}
