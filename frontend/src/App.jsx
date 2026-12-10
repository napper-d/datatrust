import { useCallback, useEffect, useRef, useState } from 'react';
import Icon from './components/Icon.jsx';
import { Badge, Modal, StatusBadge, Toast } from './components/ui.jsx';
import { getApiInfo, getHealth } from './api/client.js';
import { dataset, engines, initialRuns, issues as seedIssues } from './data/mock.js';
import Overview from './pages/Overview.jsx';
import Runs from './pages/Runs.jsx';
import Diff from './pages/Diff.jsx';
import Evidence from './pages/Evidence.jsx';
import Findings from './pages/Findings.jsx';
import Lineage from './pages/Lineage.jsx';

const NAV_GROUPS = [
  {
    label: '工作台',
    items: [{ key: 'overview', label: '概览', icon: 'grid' }]
  },
  {
    label: '测试',
    items: [
      { key: 'runs', label: '运行', icon: 'play' },
      { key: 'diff', label: '差异', icon: 'columns' },
      { key: 'evidence', label: '证据', icon: 'shield' }
    ]
  },
  {
    label: '治理',
    items: [
      { key: 'findings', label: '发现', icon: 'alert', countKey: 'findings' },
      { key: 'lineage', label: '覆盖', icon: 'branch' }
    ]
  }
];

const PAGE_LABEL = {
  overview: '概览',
  runs: '运行',
  diff: '差异',
  evidence: '证据',
  findings: '发现',
  lineage: '覆盖'
};

const PAGE_KEYS = Object.keys(PAGE_LABEL);

function initialPage() {
  const key = window.location.hash.replace('#', '');
  return PAGE_KEYS.includes(key) ? key : 'overview';
}

const SUITES = [
  { value: 'movie-dw / acceptance', label: 'movie-dw / acceptance', hint: '全部 17 条用例' },
  { value: 'movie-dw / smoke', label: 'movie-dw / smoke', hint: '核心 8 条用例' },
  { value: 'movie-dw / contract-regression', label: 'movie-dw / contract-regression', hint: '契约回归' }
];

const CONTRACTS = ['movie-dw@1.0', 'movie-dw@0.9'];
const BUILDS = ['etl-2026.12.10', 'etl-2026.12.10-rc1'];
const TRIGGERS = [
  { value: 'manual', label: '人工验收' },
  { value: 'ci', label: 'CI 触发' },
  { value: 'contract_change', label: '契约变更' }
];

function NewRunModal({ open, onClose, onCreate }) {
  const [suite, setSuite] = useState(SUITES[0].value);
  const [trigger, setTrigger] = useState('manual');
  const [contractVersion, setContractVersion] = useState(CONTRACTS[0]);
  const [sutBuild, setSutBuild] = useState(BUILDS[0]);
  const [selected, setSelected] = useState({ postgres: true, hive: true, neo4j: true });
  const [scope, setScope] = useState('all');

  useEffect(() => {
    if (open) {
      setSuite(SUITES[0].value);
      setTrigger('manual');
      setContractVersion(CONTRACTS[0]);
      setSutBuild(BUILDS[0]);
      setSelected({ postgres: true, hive: true, neo4j: true });
      setScope('all');
    }
  }, [open]);

  const toggle = (id) => setSelected((previous) => ({ ...previous, [id]: !previous[id] }));
  const chosen = Object.entries(selected)
    .filter(([, value]) => value)
    .map(([id]) => id);

  return (
    <Modal
      open={open}
      title="新建验收运行"
      sub="运行绑定契约版本与被测构建；创建 test_run 后投递到 quality.run.queue，由消费者异步执行。"
      onClose={onClose}
      footer={
        <>
          <button type="button" className="btn" onClick={onClose}>
            取消
          </button>
          <button
            type="button"
            className="btn primary"
            disabled={chosen.length === 0}
            onClick={() => onCreate({ suite, trigger, contractVersion, sutBuild, engines: chosen, scope })}
          >
            <Icon name="zap" size={16} />
            启动验收
          </button>
        </>
      }
    >
      <label className="form-field">
        <span>测试套件</span>
        <select value={suite} onChange={(event) => setSuite(event.target.value)}>
          {SUITES.map((item) => (
            <option value={item.value} key={item.value}>
              {item.label}（{item.hint}）
            </option>
          ))}
        </select>
      </label>

      <div className="form-row">
        <label className="form-field">
          <span>契约版本</span>
          <select value={contractVersion} onChange={(event) => setContractVersion(event.target.value)}>
            {CONTRACTS.map((item) => (
              <option value={item} key={item}>
                {item}
              </option>
            ))}
          </select>
        </label>
        <label className="form-field">
          <span>被测构建</span>
          <select value={sutBuild} onChange={(event) => setSutBuild(event.target.value)}>
            {BUILDS.map((item) => (
              <option value={item} key={item}>
                {item}
              </option>
            ))}
          </select>
        </label>
      </div>

      <div className="form-field">
        <span>触发方式</span>
        <div className="radio-row">
          {TRIGGERS.map((item) => (
            <label className={trigger === item.value ? 'active' : ''} key={item.value}>
              <input
                type="radio"
                name="trigger"
                value={item.value}
                checked={trigger === item.value}
                onChange={() => setTrigger(item.value)}
              />
              {item.label}
            </label>
          ))}
        </div>
      </div>

      <div className="form-field">
        <span>目标引擎</span>
        <div className="engine-picker">
          {engines.map((engine) => (
            <label className={`engine-option ${selected[engine.id] ? 'active' : ''}`} key={engine.id}>
              <input
                type="checkbox"
                checked={selected[engine.id]}
                onChange={() => toggle(engine.id)}
              />
              <span className="engine-dot" style={{ background: engine.color }} />
              <span className="engine-option-main">
                <strong>{engine.name}</strong>
                <small>{engine.mode === 'FIXTURE' ? 'fixture 回放' : 'live 连接'}</small>
              </span>
              <StatusBadge status={engine.mode} dot={false} />
            </label>
          ))}
        </div>
      </div>

      <div className="form-field">
        <span>用例范围</span>
        <div className="radio-row">
          <label className={scope === 'all' ? 'active' : ''}>
            <input
              type="radio"
              name="scope"
              value="all"
              checked={scope === 'all'}
              onChange={() => setScope('all')}
            />
            全部 17 条
          </label>
          <label className={scope === 'core' ? 'active' : ''}>
            <input
              type="radio"
              name="scope"
              value="core"
              checked={scope === 'core'}
              onChange={() => setScope('core')}
            />
            仅核心 8 条
          </label>
        </div>
      </div>

      <div className="callout">
        <Icon name="zap" size={16} />
        <span>
          提交后先落库并提交事务，再发送 JMS 消息；消费端以 runId 幂等处理。运行记录绑定契约版本与被测构建，作为本次验收的证据。
        </span>
      </div>
    </Modal>
  );
}

export default function App() {
  const [active, setActive] = useState(initialPage);
  const [runs, setRuns] = useState(initialRuns);
  const [issues, setIssues] = useState(seedIssues);
  const [selectedRunId, setSelectedRunId] = useState(null);
  const [runModal, setRunModal] = useState(false);
  const [toast, setToast] = useState(null);
  const [health, setHealth] = useState('连接中');
  const [apiInfo, setApiInfo] = useState(null);
  const seqRef = useRef(43);

  const navigate = useCallback((key) => {
    setActive(key);
    if (window.location.hash !== `#${key}`) {
      window.location.hash = key;
    }
  }, []);

  useEffect(() => {
    const onHashChange = () => {
      const key = window.location.hash.replace('#', '');
      if (PAGE_KEYS.includes(key)) setActive(key);
    };
    window.addEventListener('hashchange', onHashChange);
    return () => window.removeEventListener('hashchange', onHashChange);
  }, []);

  const notify = useCallback((message, tone = 'info') => {
    setToast({ id: Date.now(), message, tone });
  }, []);

  useEffect(() => {
    if (!toast) return undefined;
    const timer = window.setTimeout(() => setToast(null), 3600);
    return () => window.clearTimeout(timer);
  }, [toast]);

  const checkHealth = useCallback(async () => {
    const [healthResult, infoResult] = await Promise.allSettled([getHealth(), getApiInfo()]);
    if (healthResult.status === 'fulfilled') {
      setHealth(healthResult.value.status ?? 'UP');
    } else {
      setHealth('OFFLINE');
    }
    if (infoResult.status === 'fulfilled') {
      setApiInfo(infoResult.value);
    }
  }, []);

  useEffect(() => {
    checkHealth();
  }, [checkHealth]);

  const openRun = (id) => {
    setSelectedRunId(id);
    navigate('runs');
  };

  const createRun = ({ suite, trigger, contractVersion, sutBuild, engines: selectedEngines, scope }) => {
    const seq = String(seqRef.current++).padStart(4, '0');
    const id = `RUN-20261210-${seq}`;
    const cases = scope === 'core' ? 8 : 17;
    const startedAt = new Date().toLocaleString('sv-SE').slice(0, 16);
    const run = {
      id,
      suite,
      trigger,
      status: 'RUNNING',
      gate: 'PENDING',
      cases,
      passed: 0,
      failed: 0,
      duration: '—',
      startedAt,
      contractVersion,
      sutBuild,
      sutCommit: 'working',
      engines: selectedEngines
    };

    setRuns((previous) => [run, ...previous]);
    setRunModal(false);
    navigate('runs');
    notify(`已创建 ${id}，消息已投递到 quality.run.queue`, 'info');

    window.setTimeout(() => {
      setRuns((previous) =>
        previous.map((item) =>
          item.id === id
            ? { ...item, status: 'PASS', gate: 'PASS', passed: cases, failed: 0, duration: '2m 41s' }
            : item
        )
      );
      notify(`${id} 执行完成：${cases}/${cases} 通过`, 'success');
    }, 6000);
  };

  const openFindingCount = issues.filter((item) => ['OPEN', 'IN_PROGRESS'].includes(item.status)).length;

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <div className="brand">
          <div className="brand-mark">
            <Icon name="shield" size={21} />
          </div>
          <div className="brand-text">
            <strong>DataTrust</strong>
            <span>conformance evidence</span>
          </div>
        </div>

        <button type="button" className="workspace" onClick={() => notify('数据集切换（演示）', 'info')}>
          <span className="workspace-icon">
            <Icon name="database" size={16} />
          </span>
          <span className="workspace-main">
            <strong>{dataset.name}</strong>
            <small>
              {dataset.cases} cases · {dataset.implementations} impls
            </small>
          </span>
          <Icon name="chevronDown" size={14} />
        </button>

        <nav className="nav">
          {NAV_GROUPS.map((group) => (
            <div className="nav-group" key={group.label}>
              <span className="nav-label">{group.label}</span>
              {group.items.map((item) => (
                <button
                  type="button"
                  key={item.key}
                  className={`nav-item ${active === item.key ? 'active' : ''}`}
                  onClick={() => navigate(item.key)}
                >
                  <Icon name={item.icon} size={17} />
                  <span>{item.label}</span>
                  {item.countKey === 'findings' && openFindingCount > 0 && (
                    <span className="nav-count">{openFindingCount}</span>
                  )}
                </button>
              ))}
            </div>
          ))}
        </nav>

        <div className="sidebar-foot">
          <div className="env-card">
            <div className="env-head">
              <span>契约 {dataset.contractVersion}</span>
              <span className="env-state">
                <i className="dot ok" /> 3 / 3
              </span>
            </div>
            {engines.map((engine) => (
              <div className="env-row" key={engine.id}>
                <i className="dot" style={{ background: engine.color }} />
                <span>{engine.name}</span>
                <em>{engine.mode === 'FIXTURE' ? 'fixture' : engine.latency}</em>
              </div>
            ))}
          </div>
          <div className="api-foot">
            <span className={`dot ${health === 'UP' ? 'ok' : 'bad'}`} />
            <span>API {health}</span>
            <span className="api-ver">{apiInfo?.version ?? 'v0.1.0'} · local</span>
          </div>
        </div>
      </aside>

      <div className="main">
        <header className="topbar">
          <div className="topbar-left">
            <span className="crumb-chip">
              <Icon name="database" size={14} />
              {dataset.name}
            </span>
            <span className="crumb-sep">/</span>
            <span className="crumb-current">{PAGE_LABEL[active]}</span>
          </div>
          <div className="topbar-right">
            <span className={`health-pill ${health === 'UP' ? 'ok' : 'bad'}`}>
              <i className={`dot ${health === 'UP' ? 'ok' : 'bad'}`} />
              API {health}
            </span>
            <button
              type="button"
              className="icon-btn"
              aria-label="刷新状态"
              title="刷新状态"
              onClick={async () => {
                await checkHealth();
                notify('环境状态已刷新', 'info');
              }}
            >
              <Icon name="refresh" size={17} />
            </button>
            <button type="button" className="icon-btn" aria-label="通知" title="通知">
              <Icon name="bell" size={17} />
              <span className="icon-badge" />
            </button>
            <button type="button" className="btn primary" onClick={() => setRunModal(true)}>
              <Icon name="plus" size={16} />
              新建运行
            </button>
          </div>
        </header>

        <main className="content">
          {active === 'overview' && (
            <Overview runs={runs} issues={issues} onOpenRun={openRun} onNavigate={navigate} />
          )}
          {active === 'runs' && (
            <Runs
              runs={runs}
              selectedRunId={selectedRunId}
              onSelectRun={setSelectedRunId}
              onCloseRun={() => setSelectedRunId(null)}
              notify={notify}
              onNavigate={navigate}
            />
          )}
          {active === 'diff' && <Diff notify={notify} onNavigate={navigate} />}
          {active === 'evidence' && <Evidence notify={notify} onNavigate={navigate} />}
          {active === 'findings' && (
            <Findings items={issues} setItems={setIssues} notify={notify} />
          )}
          {active === 'lineage' && (
            <Lineage notify={notify} onNavigate={navigate} onOpenRun={openRun} />
          )}
        </main>
      </div>

      <NewRunModal open={runModal} onClose={() => setRunModal(false)} onCreate={createRun} />
      <Toast toast={toast} />
    </div>
  );
}
