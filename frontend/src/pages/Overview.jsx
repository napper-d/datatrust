import Icon from '../components/Icon.jsx';
import {
  Badge,
  Card,
  Empty,
  Kpi,
  PageHead,
  Progress,
  StatusBadge,
  TrendChart,
  statusMeta
} from '../components/ui.jsx';
import { triggerLabel } from '../data/uiConfig.js';

export default function Overview({
  runs,
  issues,
  dataset,
  gate,
  engines,
  assertions,
  trend,
  datasetStats,
  onOpenRun,
  onNavigate
}) {
  if (!runs.length) {
    return (
      <div className="page">
        <PageHead
          eyebrow="工作台"
          title="验收概览"
          sub={`${dataset.label} · 契约 ${dataset.contractVersion}`}
        />
        <Card>
          <Empty
            icon="play"
            title="还没有验收运行"
            sub="导入套件后点击右上角“新建运行”创建第一次验收。"
          />
        </Card>
      </div>
    );
  }

  const latest = runs[0];
  const passRate = latest.cases ? ((latest.passedCases / latest.cases) * 100).toFixed(1) : '0.0';
  const passTargetMet = Number(passRate) >= 100;
  const openIssues = issues.filter((item) => ['OPEN', 'FIXING'].includes(item.status));
  const highIssues = openIssues.filter((item) => item.severity === 'HIGH');
  const acceptedIssues = issues.filter((item) => item.status === 'ACCEPTED');
  const conformance = assertions.filter((item) => item.layer === 'CONFORMANCE');
  const conformanceFailed = conformance.filter((item) => item.result === 'FAIL').length;
  const conformanceTotal = conformance.length || gate.conformance.total;
  const conformancePassed = conformance.length
    ? conformance.filter((item) => item.result === 'PASS').length
    : gate.conformance.passed;

  return (
    <div className="page">
      <PageHead
        eyebrow="工作台"
        title="验收概览"
        sub={`${dataset.label} · 契约 ${dataset.contractVersion} · 被测构建 ${dataset.sutBuild}`}
        actions={
          <>
            <button type="button" className="btn" onClick={() => onNavigate('evidence')}>
              <Icon name="shield" size={16} />
              查看证据
            </button>
            <button type="button" className="btn" onClick={() => onOpenRun(latest.id)}>
              <Icon name="arrowRight" size={16} />
              查看本次运行
            </button>
          </>
        }
      />

      <div className={`banner banner-${statusMeta(gate.status).tone}`}>
        <div className="banner-icon">
          <Icon name="shield" size={20} />
        </div>
        <div className="banner-main">
          <strong>验收 Gate：{gate.label}</strong>
          <span>
            {gate.policy} 验收评分 {gate.score}/100，判定于 {gate.decidedAt}。
          </span>
        </div>
        <div className="banner-side">
          <Badge tone="red">HIGH 失败 {gate.high}</Badge>
          <Badge tone="amber">MEDIUM 告警 {gate.medium}</Badge>
          <Badge tone={gate.blockers ? 'red' : 'gray'}>BLOCKER {gate.blockers}</Badge>
        </div>
        <button type="button" className="btn btn-ghost" onClick={() => onNavigate('evidence')}>
          查看证据
          <Icon name="chevronRight" size={15} />
        </button>
      </div>

      <div className="kpi-grid">
        <Kpi
          label="本次验收"
          value={
            latest.status === 'RUNNING'
              ? '执行中'
              : `${latest.passed}/${latest.passed + latest.failed + latest.error}`
          }
          sub={`${latest.id} · 查询实现项通过率`}
          icon="play"
          tone="indigo"
        />
        <Kpi
          label="契约覆盖"
          value={`${dataset.cases}/${dataset.cases}`}
          sub={`${dataset.implementations} 个查询实现 · ${dataset.engines} 个引擎`}
          icon="target"
          tone="green"
        />
        <Kpi
          label="一致性证据"
          value={`${conformancePassed}/${conformanceTotal}`}
          sub={`${conformanceFailed} 失败 · 契约 ${dataset.contractVersion}`}
          icon="shield"
          tone={conformanceFailed > 0 ? 'violet' : 'green'}
        />
        <Kpi
          label="未关闭发现"
          value={openIssues.length}
          sub={`${highIssues.length} 个高优 · ${acceptedIssues.length} 个已接受`}
          icon="alert"
          tone={highIssues.length > 0 ? 'amber' : 'green'}
        />
      </div>

      <div className="grid grid-2-1">
        <Card
          title="用例通过率"
          sub="最近 8 次验收运行 · 契约用例通过率"
          actions={<Badge tone="violet">目标 100%</Badge>}
        >
          <TrendChart data={trend} />
          <div className="trend-foot">
            <span>
              <i className="legend-dot tone-green" /> 全部通过
            </span>
            <span>
              <i className="legend-dot tone-amber" /> 有失败
            </span>
            <span className="muted">
              最近一次 {passRate}%，{passTargetMet ? '已达到 100% 用例目标' : '未达到 100% 用例目标'}
            </span>
          </div>
        </Card>

        <Card title="引擎状态" sub={`本次验收使用 ${engines.length} 个目标引擎`}>
          <div className="engine-list">
            {engines.map((engine) => (
              <div className="engine-row" key={engine.id}>
                <span className="engine-dot" style={{ background: engine.color }} />
                <div className="engine-main">
                  <strong>{engine.name}</strong>
                  <span>{engine.role}</span>
                </div>
                <div className="engine-meta">
                  <StatusBadge status={engine.mode} dot={false} />
                  <span className="mono">{engine.latency}</span>
                </div>
              </div>
            ))}
          </div>
          <div className="engine-foot">
            <div>
              <span>在线引擎</span>
              <strong>
                {engines.filter((engine) => engine.status === 'UP').length}/{engines.length}
              </strong>
            </div>
            <div>
              <span>契约版本</span>
              <strong>{dataset.contractVersion}</strong>
            </div>
          </div>
          {datasetStats.length > 0 && (
            <div className="dataset-stats">
              {datasetStats.map((item) => (
                <div key={item.label}>
                  <strong>{item.value}</strong>
                  <span>{item.label}</span>
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>

      <div className="grid grid-3-2">
        <Card
          title="最近运行"
          sub="每次运行绑定契约版本与被测构建"
          actions={
            <button type="button" className="link-btn" onClick={() => onNavigate('runs')}>
              全部运行
              <Icon name="chevronRight" size={14} />
            </button>
          }
          bodyClass="flush"
        >
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>运行</th>
                  <th>触发 / 套件</th>
                  <th>用例</th>
                  <th>耗时</th>
                  <th>Gate</th>
                  <th>开始时间</th>
                </tr>
              </thead>
              <tbody>
                {runs.slice(0, 5).map((run) => (
                  <tr key={run.id} className="clickable" onClick={() => onOpenRun(run.id)}>
                    <td>
                      <div className="cell-main">
                        <StatusBadge status={run.status} />
                        <span className="mono">{run.id}</span>
                      </div>
                    </td>
                    <td>
                      <div className="cell-main">{triggerLabel(run.trigger)}</div>
                      <span className="cell-sub">{run.suite.split(' / ')[1]}</span>
                    </td>
                    <td>
                      <div className="case-cell">
                        <span>
                          {run.passedCases}/{run.cases}
                        </span>
                        <Progress
                          value={run.cases ? (run.passedCases / run.cases) * 100 : 0}
                          tone={run.failedCases ? 'amber' : 'green'}
                        />
                      </div>
                    </td>
                    <td className="mono">{run.duration}</td>
                    <td>
                      <StatusBadge status={run.gate} dot={false} />
                    </td>
                    <td className="muted mono">{run.startedAt.slice(5)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </Card>

        <Card
          title="未关闭发现"
          sub="由失败的差异或证据项登记"
          actions={
            <button type="button" className="link-btn" onClick={() => onNavigate('findings')}>
              测试发现
              <Icon name="chevronRight" size={14} />
            </button>
          }
          bodyClass="flush"
        >
          <div className="issue-mini-list">
            {openIssues.length === 0 && (
              <div className="kanban-empty">当前没有未关闭的发现</div>
            )}
            {openIssues
              .slice()
              .sort((a, b) => (a.severity === 'HIGH' ? -1 : 1))
              .slice(0, 4)
              .map((issue) => (
                <button
                  type="button"
                  className="issue-mini"
                  key={issue.id}
                  onClick={() => onNavigate('findings')}
                >
                  <span className={`severity-bar severity-${issue.severity.toLowerCase()}`} />
                  <span className="issue-mini-main">
                    <strong>{issue.title}</strong>
                    <span>
                      <span className="mono">{issue.id}</span> · {issue.caseId} · {issue.owner}
                    </span>
                  </span>
                  <StatusBadge status={issue.status} dot={false} />
                </button>
              ))}
          </div>
          <div className="issue-mini-foot">
            <span>
              <Icon name="git" size={14} /> 绑定契约 {dataset.contractVersion}
            </span>
            <span>
              <Icon name="alert" size={14} /> {openIssues.length} 个未关闭
            </span>
          </div>
        </Card>
      </div>
    </div>
  );
}
