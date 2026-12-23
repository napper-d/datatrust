import { useMemo, useState } from 'react';
import { exportReport } from '../api/client.js';
import Icon from '../components/Icon.jsx';
import { Drawer, Empty, Field, Progress, StatusBadge } from '../components/ui.jsx';
import { triggerLabel } from '../data/uiConfig.js';

function engineStats(engines, runRows) {
  return engines.map((engine) => {
    const applicable = runRows.filter((item) => item[engine.id]);
    const failed = applicable.filter((item) => item[engine.id] !== 'PASS').length;
    return { engine, total: applicable.length, failed };
  });
}

function Pipeline({ run }) {
  const steps = [
    { label: '创建运行', detail: `测试 #${run.id.slice(-4)}`, time: '—' },
    { label: '提交任务', detail: run.status === 'PENDING' ? '等待后台处理' : '已提交', time: '—' },
    { label: '查询执行', detail: `${run.completed} / ${run.cases} 条用例完成`, time: '—' },
    { label: '结果核对', detail: `${run.passed} 查询通过 / ${run.failed} 失败`, time: '—' },
    { label: '问题跟踪', detail: '自动建单 / 关闭', time: '—' },
    { label: '验收结果', detail: `${run.gate}`, time: '—' }
  ];

  return (
    <ol className="pipeline">
      {steps.map((step, index) => {
        const state =
          ['CANCELLED', 'FAILED'].includes(run.status) && index >= 2
            ? index === 2
              ? 'warn'
              : 'pending'
            : (run.status === 'PENDING' && index > 0) ||
                (run.status === 'RUNNING' && index > 2) ||
                (index === steps.length - 1 && run.gate === 'PENDING')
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
            <span className="pipeline-time mono">
              {state === 'pending'
                ? ['CANCELLED', 'FAILED'].includes(run.status)
                  ? '未完成'
                  : '等待'
                : step.time}
            </span>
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
            结果对比
          </button>
        </>
      }
    >
      <div className="drawer-status">
        <StatusBadge status={run.status} />
        <span className="muted">验收</span>
        <StatusBadge status={run.gate} dot={false} />
        <span className="drawer-status-spacer" />
        <span className="mono muted">{run.contractVersion}</span>
      </div>

      <div className="meta-grid">
        <Field label="配置版本">{run.contractVersion}</Field>
        <Field label="代码提交">{run.sutCommit}</Field>
        <Field label="被测构建">{run.sutBuild}</Field>
        <Field label="触发方式">{triggerLabel(run.trigger)}</Field>
        <Field label="开始时间">{run.startedAt}</Field>
        <Field label="耗时">{run.duration}</Field>
        <Field label="用例">
          {run.passedCases} 通过 / {run.failedCases} 失败
          {run.errorCases ? ` / ${run.errorCases} 错误` : ''}
        </Field>
        <Field label="查询">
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
                {engines.map((e) => (
                  <th key={e.id}>{e.name}</th>
                ))}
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
                  {engines
                    .map((e) => e.id)
                    .map((engine) => (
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
