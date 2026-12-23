import { useState } from 'react';
import { exportReport } from '../api/client.js';
import Icon from '../components/Icon.jsx';
import {
  Badge,
  Card,
  Drawer,
  Empty,
  Field,
  PageHead,
  Progress,
  ScoreRing,
  Segmented,
  StatusBadge
} from '../components/ui.jsx';

const LAYER_LABEL = {
  CONFORMANCE: '查询核对',
  RELIABILITY: '质量规则'
};

const TYPE_LABEL = {
  QUERY_CONFORMANCE: '查询结果核对',
  RESULT_CONTRACT: '结果配置',
  PERFORMANCE_BUDGET: '性能预算',
  DATA_ASSERTION: '数据可靠性'
};

function countBy(items, result) {
  return items.filter((item) => item.result === result).length;
}

export default function Evidence({
  run,
  assertions,
  gate,
  evaluating,
  onEvaluate,
  notify,
  onNavigate,
  onRegister,
  onIssue
}) {
  const [layer, setLayer] = useState('ALL');
  const [result, setResult] = useState('ALL');
  const [selectedId, setSelectedId] = useState(null);
  const [exporting, setExporting] = useState(null);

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

  const filtered = assertions.filter((item) => {
    const matchLayer = layer === 'ALL' || item.layer === layer;
    const matchResult = result === 'ALL' || item.result === result;
    return matchLayer && matchResult;
  });

  const selected = assertions.find((item) => item.id === selectedId) ?? null;
  const pass = countBy(assertions, 'PASS');
  const warn = countBy(assertions, 'WARN');
  const fail = countBy(assertions, 'FAIL');
  const conformance = assertions.filter((item) => item.layer === 'CONFORMANCE');
  const reliability = assertions.filter((item) => item.layer === 'RELIABILITY');
  const conformanceRate = gate.conformance.total
    ? (gate.conformance.passed / gate.conformance.total) * 100
    : 0;

  return (
    <div className="page">
      <PageHead
        title="质量检查"
        actions={
          <>
            <button
              type="button"
              className="btn"
              disabled={!run || Boolean(exporting)}
              title={!run ? '先在「运行」页选择一次运行' : '导出当前选中运行的 JSON 报告'}
              onClick={() => handleExport('json')}
            >
              <Icon name="download" size={16} />
              {exporting === 'json' ? '导出中…' : '导出 JSON'}
            </button>
            <button
              type="button"
              className="btn"
              disabled={!run || Boolean(exporting)}
              title={!run ? '先在「运行」页选择一次运行' : '导出当前选中运行的 Markdown 报告'}
              onClick={() => handleExport('md')}
            >
              <Icon name="download" size={16} />
              {exporting === 'md' ? '导出中…' : '导出 Markdown'}
            </button>
            <button
              type="button"
              className="btn primary"
              disabled={!run || evaluating || run.status !== 'COMPLETED'}
              onClick={onEvaluate}
            >
              <Icon name="refresh" size={16} />
              {evaluating ? '评估中…' : '重新评估'}
            </button>
          </>
        }
      />

      <div className="gate-card">
        <div className="gate-score">
          <ScoreRing value={gate.score} />
          <span className="muted">验收评分 · 判定于 {gate.decidedAt}</span>
        </div>
        <div className="gate-main">
          <div className="gate-head">
            <h2>验收结果</h2>
            <StatusBadge status={gate.status} label={gate.label} />
          </div>
          <p>{gate.policy}</p>
          <div className="gate-bars">
            <div>
              <span>查询核对通过率</span>
              <strong>
                {gate.conformance.passed}/{gate.conformance.total}
              </strong>
              <Progress value={conformanceRate} tone="green" />
            </div>
            <div>
              <span>高优先级问题</span>
              <strong>{gate.high} 项</strong>
            </div>
            <div>
              <span>阻塞项</span>
              <strong>{gate.blockers}</strong>
            </div>
          </div>
        </div>
        <div className="gate-side">
          <div className="gate-count gate-count-red">
            <strong>{fail}</strong>
            <span>失败</span>
          </div>
          <div className="gate-count gate-count-amber">
            <strong>{warn}</strong>
            <span>告警</span>
          </div>
          <div className="gate-count gate-count-green">
            <strong>{pass}</strong>
            <span>通过</span>
          </div>
        </div>
      </div>

      <div className="toolbar toolbar-wrap">
        <Segmented
          options={[
            { value: 'ALL', label: '全部层级', count: assertions.length },
            { value: 'CONFORMANCE', label: '一致性', count: conformance.length },
            { value: 'RELIABILITY', label: '可靠性', count: reliability.length }
          ]}
          value={layer}
          onChange={setLayer}
        />
        <Segmented
          options={[
            { value: 'ALL', label: '全部结果', count: assertions.length },
            { value: 'FAIL', label: '失败', count: fail },
            { value: 'WARN', label: '告警', count: warn },
            { value: 'PASS', label: '通过', count: pass }
          ]}
          value={result}
          onChange={setResult}
          size="sm"
        />
        <span className="toolbar-count">{filtered.length} 条证据</span>
      </div>

      <Card bodyClass="flush">
        {assertions.length === 0 ? (
          <Empty icon="shield" title="还没有证据项" sub="测试结束后可查看查询和质量规则的检查结果。" />
        ) : (
          <div className="table-wrap">
            <table className="table checks-table">
              <thead>
                <tr>
                  <th>检查项</th>
                  <th>层级</th>

                  <th>目标</th>
                  <th>严重级别</th>
                  <th>结果</th>
                  <th>观测值</th>
                  <th>阈值</th>
                  <th>负责人</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {filtered.map((item) => (
                  <tr key={item.id} className="clickable" onClick={() => setSelectedId(item.id)}>
                    <td>
                      <div className="cell-main">
                        <span className="mono">{item.id}</span>
                        <strong>{item.layer === 'CONFORMANCE' ? '查询核对' : item.target}</strong>
                        {item.scope === 'sample' && <Badge tone="amber">抽样</Badge>}
                      </div>
                    </td>
                    <td>
                      <Badge tone={item.layer === 'CONFORMANCE' ? 'violet' : 'gray'}>
                        {LAYER_LABEL[item.layer]}
                      </Badge>
                    </td>

                    <td className="mono muted">{item.target}</td>
                    <td>
                      <StatusBadge status={item.severity} dot={false} />
                    </td>
                    <td>
                      <StatusBadge status={item.result} dot={false} />
                    </td>
                    <td className="mono nowrap">{item.observed}</td>
                    <td className="mono muted">{item.threshold}</td>
                    <td className="muted">{item.owner}</td>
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

      <Drawer
        open={Boolean(selected)}
        title={selected ? `${selected.id} · ${selected.name}` : ''}
        sub={selected ? `${LAYER_LABEL[selected.layer]} · ${TYPE_LABEL[selected.type] ?? selected.type}` : ''}
        onClose={() => setSelectedId(null)}
        footer={
          selected && (
            <>
              <button
                type="button"
                className="btn"
                onClick={() => {
                  selected.issue ? onIssue(selected.issue) : onNavigate('findings');
                }}
              >
                <Icon name="alert" size={16} />
                查看关联问题
              </button>
              <button type="button" className="btn primary" onClick={() => onRegister(selected.caseId)}>
                <Icon name="plus" size={16} />
                登记问题
              </button>
            </>
          )
        }
      >
        {selected && (
          <>
            <div className="drawer-status">
              <StatusBadge status={selected.result} />
              <StatusBadge status={selected.severity} dot={false} />
              <Badge tone={selected.layer === 'CONFORMANCE' ? 'violet' : 'gray'}>
                {LAYER_LABEL[selected.layer]}
              </Badge>
              <span className="drawer-status-spacer" />
              <span className="muted">负责人 {selected.owner}</span>
            </div>

            <div className="compare-box">
              <div>
                <span>观测值</span>
                <strong className={selected.result === 'PASS' ? 'tone-green-text' : 'tone-red-text'}>
                  {selected.observed}
                </strong>
              </div>
              <Icon name="arrowRight" size={18} />
              <div>
                <span>阈值</span>
                <strong>{selected.threshold}</strong>
              </div>
            </div>

            <div className="detail-block">
              <span className="detail-label">说明</span>
              <p>{selected.detail}</p>
            </div>

            <h3 className="section-label">校验方式</h3>
            <pre className="code-block">{selected.query}</pre>

            <div className="meta-grid">
              <Field label="检查编号">{selected.id}</Field>
              <Field label="样本范围">
                {selected.scope === 'sample'
                  ? `抽样库${selected.sampleSize ? ` · ${selected.sampleSize.toLocaleString()} 行` : ''}`
                  : '—'}
              </Field>
              <Field label="类型">{TYPE_LABEL[selected.type] ?? selected.type}</Field>
              <Field label="目标">{selected.target}</Field>
              <Field label="严重级别">
                <StatusBadge status={selected.severity} dot={false} />
              </Field>
              <Field label="关联问题">{selected.issue ?? <span className="muted">无</span>}</Field>
              <Field label="配置版本">{run?.contractVersion ?? '—'}</Field>
            </div>
          </>
        )}
      </Drawer>
    </div>
  );
}
