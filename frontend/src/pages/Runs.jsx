import { useMemo, useState } from 'react';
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
import {
  caseCatalog,
  engines,
  runCaseResults,
  triggerLabels
} from '../data/mock.js';

const FILTERS = [
  { value: 'ALL', label: '全部' },
  { value: 'PASS', label: '通过' },
  { value: 'WARN', label: '告警' },
  { value: 'BLOCK', label: '阻断' },
  { value: 'RUNNING', label: '运行中' }
];

function engineStats() {
  return engines.map((engine) => {
    const applicable = runCaseResults.filter((item) => item[engine.id]);
    const failed = applicable.filter((item) => item[engine.id] !== 'PASS').length;
    return { engine, total: applicable.length, failed };
  });
}

function Pipeline({ run }) {
  const steps = [
    { label: '创建运行', detail: `test_run ${run.id.slice(-4)}`, time: '13:42:03' },
    { label: 'JMS 入队', detail: 'quality.run.queue', time: '13:42:03' },
    { label: 'PostgreSQL', detail: '11 条查询', time: '13:42:04' },
    { label: 'Hive / Spark', detail: '10 条查询', time: '13:42:05' },
    { label: 'Neo4j', detail: '12 条查询', time: '13:42:06' },
    { label: '归一化比较', detail: '131 行 / 3 引擎', time: '13:42:07' },
    { label: '证据与 Gate', detail: `${run.gate} · 100% 目标`, time: '13:42:08' }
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

export function RunDrawer({ run, onClose, notify, onNavigate }) {
  const stats = useMemo(engineStats, []);

  if (!run) return null;
  const cases = runCaseResults.slice(0, Math.min(run.cases, runCaseResults.length));

  return (
    <Drawer
      open={Boolean(run)}
      title={run.id}
      sub={`${run.suite} · ${triggerLabels[run.trigger] ?? run.trigger}`}
      onClose={onClose}
      width={620}
      footer={
        <>
          <button type="button" className="btn" onClick={() => notify('证据包导出任务已创建（演示）', 'info')}>
            <Icon name="download" size={16} />
            导出证据包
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
        <Field label="触发方式">{triggerLabels[run.trigger] ?? run.trigger}</Field>
        <Field label="开始时间">{run.startedAt}</Field>
        <Field label="耗时">{run.duration}</Field>
        <Field label="用例">
          {run.passed} 通过 / {run.failed} 失败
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
            <Progress value={((total - failed) / total) * 100} tone={failed ? 'amber' : 'green'} />
            <span className="muted">{failed ? `${failed} 条失败` : '全部通过'}</span>
          </div>
        ))}
      </div>

      <h3 className="section-label">用例明细</h3>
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
            {cases.map((item) => (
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
    </Drawer>
  );
}

export default function Runs({ runs, selectedRunId, onSelectRun, onCloseRun, notify, onNavigate }) {
  const [filter, setFilter] = useState('ALL');
  const [query, setQuery] = useState('');

  const filtered = runs.filter((run) => {
    const matchStatus = filter === 'ALL' || run.status === filter;
    const text = `${run.id} ${run.suite} ${run.contractVersion} ${run.sutBuild}`.toLowerCase();
    return matchStatus && text.includes(query.toLowerCase());
  });

  const selected = runs.find((run) => run.id === selectedRunId) ?? null;

  return (
    <div className="page">
      <PageHead
        eyebrow="测试"
        title="验收运行"
        sub="每次运行绑定契约版本与被测构建；异步执行后产出差异、证据与 Gate 结论。"
        actions={
          <button type="button" className="btn" onClick={() => notify('运行列表已刷新（演示）', 'info')}>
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
        {filtered.length === 0 ? (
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
                  <tr key={run.id} className="clickable" onClick={() => onSelectRun(run.id)}>
                    <td>
                      <div className="cell-main">
                        <StatusBadge status={run.status} />
                        <span className="mono">{run.id}</span>
                      </div>
                      <span className="cell-sub mono">{run.suite.split(' / ')[1]}</span>
                    </td>
                    <td>
                      <div className="cell-main">{triggerLabels[run.trigger] ?? run.trigger}</div>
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
                            style={{ background: run.engines.includes(engine.id) ? engine.color : undefined }}
                            title={`${engine.name}${run.engines.includes(engine.id) ? '' : '（未使用）'}`}
                          />
                        ))}
                      </div>
                    </td>
                    <td>
                      <div className="case-cell">
                        <span>
                          {run.passed}/{run.cases}
                        </span>
                        <Progress value={(run.passed / run.cases) * 100} tone={run.failed ? 'amber' : 'green'} />
                      </div>
                    </td>
                    <td className="mono">{run.duration}</td>
                    <td>
                      <StatusBadge status={run.gate} dot={false} />
                    </td>
                    <td className="muted mono">{run.startedAt}</td>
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

      <RunDrawer run={selected} onClose={onCloseRun} notify={notify} onNavigate={onNavigate} />
    </div>
  );
}
