import { useCallback, useEffect, useMemo, useState } from 'react';
import Icon from './components/Icon.jsx';
import PackPanel from './components/PackPanel.jsx';
import { Modal, Toast } from './components/ui.jsx';
import { usePlatform } from './data/usePlatform.js';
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

const TRIGGERS = [
  { value: 'manual', label: '人工验收' },
  { value: 'ci', label: 'CI 触发' },
  { value: 'contract_change', label: '契约变更' }
];

function initialPage() {
  const key = window.location.hash.replace('#', '');
  return PAGE_KEYS.includes(key) ? key : 'overview';
}

function NewRunModal({ open, onClose, onCreate, suites, latestRun, busy }) {
  const [suiteId, setSuiteId] = useState('');
  const [trigger, setTrigger] = useState('manual');
  const [sutBuild, setSutBuild] = useState('');
  const [sutCommit, setSutCommit] = useState('');

  useEffect(() => {
    if (!open) return;
    setSuiteId(String(suites[0]?.id ?? ''));
    setTrigger('manual');
    setSutBuild(latestRun?.sutBuild ?? 'etl-local');
    setSutCommit(latestRun?.sutCommit ?? 'working');
  }, [open, suites, latestRun]);

  const suite = suites.find((item) => String(item.id) === suiteId) ?? suites[0] ?? null;
  const contractVersion = suite ? `${suite.name}@${suite.version}` : '—';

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
            disabled={!suite || busy}
            onClick={() =>
              onCreate({ suiteId: suite?.id, trigger, contractVersion, sutBuild, sutCommit })
            }
          >
            <Icon name="zap" size={16} />
            {busy ? '提交中…' : '启动验收'}
          </button>
        </>
      }
    >
      <label className="form-field">
        <span>测试套件</span>
        <select value={suiteId} onChange={(event) => setSuiteId(event.target.value)}>
          {suites.length === 0 && <option value="">尚未导入套件</option>}
          {suites.map((item) => (
            <option value={String(item.id)} key={item.id}>
              {item.name}（{item.cases} 用例 / {item.implementations} 实现）
            </option>
          ))}
        </select>
      </label>

      <div className="form-row">
        <label className="form-field">
          <span>契约版本</span>
          <input value={contractVersion} readOnly />
        </label>
        <label className="form-field">
          <span>被测构建</span>
          <input
            value={sutBuild}
            onChange={(event) => setSutBuild(event.target.value)}
            placeholder="etl-2026.12.10"
          />
        </label>
      </div>

      <label className="form-field">
        <span>被测提交</span>
        <input
          value={sutCommit}
          onChange={(event) => setSutCommit(event.target.value)}
          placeholder="a1b2c3d"
        />
      </label>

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

      <div className="callout">
        <Icon name="zap" size={16} />
        <span>
          提交后先落库并提交事务，再发送 JMS 消息；消费端以 runId 幂等处理。运行记录绑定契约版本与被测构建，作为本次验收的证据。
        </span>
      </div>
    </Modal>
  );
}

function Loading() {
  return (
    <div className="page">
      <div className="empty-state">
        <Icon name="refresh" size={22} />
        <strong>正在加载平台数据</strong>
        <span>读取套件、运行与问题台账…</span>
      </div>
    </div>
  );
}

function ErrorState({ message, onRetry }) {
  return (
    <div className="page">
      <div className="empty-state">
        <Icon name="alert" size={22} />
        <strong>无法连接后端 API</strong>
        <span className="mono">{message}</span>
        <button type="button" className="btn primary" onClick={onRetry}>
          <Icon name="refresh" size={16} />
          重试
        </button>
      </div>
    </div>
  );
}

export default function App() {
  const platform = usePlatform();
  const {
    loading,
    error,
    suites,
    runs,
    issues,
    dataset,
    trend,
    engines,
    packs,
    loadPacks,
    importPack,
    selectedRun,
    setSelectedRunId,
    runRows,
    diffs,
    assertions,
    gate,
    refresh,
    reload,
    createRun,
    patchIssue,
    createIssue,
    evaluateGate
  } = platform;

  const [active, setActive] = useState(initialPage);
  const [runModal, setRunModal] = useState(false);
  const [packOpen, setPackOpen] = useState(false);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [creating, setCreating] = useState(false);
  const [evaluating, setEvaluating] = useState(false);
  const [toast, setToast] = useState(null);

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

  const openRun = (id) => {
    const run = runs.find((item) => item.id === id || item.runId === id);
    setSelectedRunId(run?.runId ?? id);
    setDrawerOpen(true);
    navigate('runs');
  };

  const handleCreateRun = async (payload) => {
    setCreating(true);
    try {
      const created = await createRun(payload);
      setRunModal(false);
      setDrawerOpen(true);
      navigate('runs');
      notify(`已创建 ${created.id}，等待执行`, 'info');
    } catch (err) {
      notify(`创建失败：${err.message}`, 'error');
    } finally {
      setCreating(false);
    }
  };

  const handleEvaluate = async () => {
    if (!selectedRun) return;
    setEvaluating(true);
    try {
      const result = await evaluateGate(selectedRun.runId);
      notify(`Gate 已重新评估：${result.decision}`, 'success');
    } catch (err) {
      notify(`评估失败：${err.message}`, 'error');
    } finally {
      setEvaluating(false);
    }
  };

  const handlePatchIssue = async (issue, status) => {
    try {
      await patchIssue(issue.issueId, status);
      notify(`${issue.id} 已更新为 ${status}`, 'success');
    } catch (err) {
      notify(`更新失败：${err.message}`, 'error');
    }
  };

  const handleCreateIssue = async (payload) => {
    const created = await createIssue(payload);
    notify(`已登记问题 #${created.id}`, 'success');
    return created;
  };

  const lineageDetails = useMemo(() => {
    const out = {};
    for (const item of platform.cases) {
      const findings = issues.filter((issue) => issue.caseId === item.id).map((issue) => issue.id);
      if (findings.length) out[item.id] = { diff: null, findings, gate: 'BLOCK' };
    }
    return out;
  }, [platform.cases, issues]);

  const openFindingCount = issues.filter((item) => ['OPEN', 'FIXING'].includes(item.status)).length;

  const content = () => {
    if (loading) return <Loading />;
    if (error) return <ErrorState message={error} onRetry={reload} />;
    if (active === 'overview') {
      return (
        <Overview
          runs={runs}
          issues={issues}
          dataset={dataset}
          gate={gate}
          engines={engines}
          assertions={assertions}
          trend={trend}
          datasetStats={[]}
          onOpenRun={openRun}
          onNavigate={navigate}
        />
      );
    }
    if (active === 'runs') {
      return (
        <Runs
          runs={runs}
          caseCatalog={platform.cases}
          engines={engines}
          runRows={runRows}
          selectedRun={selectedRun}
          drawerOpen={drawerOpen}
          onSelectRun={(id) => {
            setSelectedRunId(id);
            setDrawerOpen(true);
          }}
          onCloseRun={() => setDrawerOpen(false)}
          onRefresh={async () => {
            await refresh();
            notify('运行列表已刷新', 'info');
          }}
          notify={notify}
          onNavigate={navigate}
        />
      );
    }
    if (active === 'diff') {
      return (
        <Diff
          run={selectedRun}
          runs={runs}
          diffs={diffs}
          engines={engines}
          onSelectRun={setSelectedRunId}
          notify={notify}
          onNavigate={navigate}
        />
      );
    }
    if (active === 'evidence') {
      return (
        <Evidence
          run={selectedRun}
          assertions={assertions}
          gate={gate}
          evaluating={evaluating}
          onEvaluate={handleEvaluate}
          notify={notify}
          onNavigate={navigate}
        />
      );
    }
    if (active === 'findings') {
      return (
        <Findings
          items={issues}
          cases={platform.cases}
          run={selectedRun}
          onPatch={handlePatchIssue}
          onCreate={handleCreateIssue}
          notify={notify}
        />
      );
    }
    if (active === 'lineage') {
      return (
        <Lineage
          caseCatalog={platform.cases}
          dataset={dataset}
          engines={engines}
          initialRuns={runs}
          issues={issues}
          lineageDetails={lineageDetails}
          runCaseResults={runRows}
          gate={gate}
          notify={notify}
          onNavigate={navigate}
          onOpenRun={openRun}
        />
      );
    }
    return null;
  };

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

        <button
          type="button"
          className="workspace"
          aria-label={`${dataset.name}：${dataset.cases} cases · ${dataset.implementations} impls`}
          title="数据集与契约：文件放哪、现在差什么"
          onClick={() => setPackOpen(true)}
        >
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
                  aria-label={item.label}
                  title={item.label}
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
                <i className="dot ok" /> {engines.filter((engine) => engine.status === 'UP').length} /{' '}
                {engines.length}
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
            <span className={`dot ${error ? 'bad' : 'ok'}`} />
            <span>API {error ? 'OFFLINE' : 'UP'}</span>
            <span className="api-ver">v0.1.0 · local</span>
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
            <span className={`health-pill ${error ? 'bad' : 'ok'}`}>
              <i className={`dot ${error ? 'bad' : 'ok'}`} />
              API {error ? 'OFFLINE' : 'UP'}
            </span>
            <button
              type="button"
              className="icon-btn"
              aria-label="刷新数据"
              title="刷新数据"
              onClick={async () => {
                await refresh();
                notify('数据已刷新', 'info');
              }}
            >
              <Icon name="refresh" size={17} />
            </button>
            <button type="button" className="btn primary" onClick={() => setRunModal(true)}>
              <Icon name="plus" size={16} />
              新建运行
            </button>
          </div>
        </header>

        <main className="content">{content()}</main>
      </div>

      <NewRunModal
        open={runModal}
        onClose={() => setRunModal(false)}
        onCreate={handleCreateRun}
        suites={suites}
        latestRun={runs[0]}
        busy={creating}
      />
      <PackPanel
        open={packOpen}
        onClose={() => setPackOpen(false)}
        packs={packs}
        onRefresh={loadPacks}
        onImport={importPack}
        notify={notify}
      />
      <Toast toast={toast} />
    </div>
  );
}
