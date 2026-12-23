import { useEffect, useState, useRef } from 'react';
import {
  FileChartColumn,
  History,
  GitCompareArrows,
  Network,
  ChevronDown,
  Database,
  ShieldCheck,
  CircleDot,
  Sparkles,
  Plus,
  Download,
  Menu,
  RefreshCw
} from 'lucide-react';
import { usePlatform } from './data/usePlatform';
import { PlatformContext, useApp } from './report/context';
import { buildGroups, finished, problem } from './report/model';
import { RunPicker, Empty } from './report/Controls';
import { Logo } from './report/art';
import { Modal, Drawer, Toast } from './components/ui';
import NewRunModal from './components/NewRun';
import PackPanel from './components/PackPanel';
import QueryDraft from './components/QueryDraft';
import { exportReport } from './api/client';
import { RunDrawer } from './pages/Runs';
import Report from './pages/Overview';
import Records from './report/History';
import Compare from './report/Compare';
import Coverage from './report/Coverage';
import Findings from './pages/Findings';
import Evidence from './pages/Evidence';
import Lineage from './pages/Lineage';
const pages = {
  report: ['测试报告', FileChartColumn],
  runs: ['运行记录', History],
  compare: ['结果对比', GitCompareArrows],
  coverage: ['覆盖分析', Network],
  rules: ['质量检查', ShieldCheck],
  issues: ['问题跟踪', CircleDot],
  data: ['数据管理', Database],
  graph: ['完整关系图', Network]
};
const keys = Object.keys(pages);
const aliases = {
  overview: 'report',
  diff: 'compare',
  lineage: 'graph',
  evidence: 'rules',
  findings: 'issues'
};
function Header() {
  const { page, go, open, p, refreshing, refresh, active: currentCase } = useApp();
  const issues = p.issues.filter((x) => ['OPEN', 'FIXING'].includes(x.status));
  const [expanded, set] = useState(false);
  const ref = useRef(null);
  useEffect(() => {
    function outside(e) {
      if (!ref.current?.contains(e.target) || e.key === 'Escape') set(false);
    }
    document.addEventListener('pointerdown', outside);
    document.addEventListener('keydown', outside);
    document.addEventListener('focusin', outside);
    return () => {
      document.removeEventListener('pointerdown', outside);
      document.removeEventListener('keydown', outside);
      document.removeEventListener('focusin', outside);
    };
  }, []);
  useEffect(() => set(false), [page]);
  const hasDiff = p.diffs.length > 0;
  function navLink(p) {
    const [label, Icon] = pages[p],
      selected = page === p || (page === 'graph' && p === 'coverage');
    return (
      <button
        key={p}
        className={selected ? 'hot' : ''}
        onClick={() => {
          set(false);
          p === 'data' ? open('data') : go(p);
        }}
        aria-current={selected ? 'page' : undefined}
      >
        <Icon />
        {label}
        {p === 'compare' && hasDiff && <i className="dot" />}
        {p === 'issues' && !!issues.length && <small>{issues.length}</small>}
      </button>
    );
  }
  return (
    <header className="mast">
      <div className="mast-inner">
        <button className="logo" onClick={() => go('report')} aria-label="DataTrust 首页">
          <Logo />
          <strong>DataTrust</strong>
        </button>
        <div className="major">{keys.slice(0, 4).map(navLink)}</div>
        <div className="dropdown" ref={ref}>
          <button
            aria-label="更多功能"
            className={'more-trigger ' + (keys.slice(4, 7).includes(page) ? 'hot' : '')}
            aria-expanded={expanded}
            onClick={() => set(!expanded)}
          >
            <span>更多</span>
            <ChevronDown />
            <Menu />
          </button>
          {expanded && <div className="pop">{keys.slice(4, 7).map(navLink)}</div>}
        </div>
        <div className="mast-actions">
          <button
            className="refresh"
            aria-label="刷新数据"
            title="刷新数据"
            disabled={refreshing}
            onClick={refresh}
          >
            <RefreshCw className={refreshing ? 'spin' : ''} size={17} />
          </button>
          <button
            className="launch-ai"
            onClick={() =>
              open(
                'draft',
                p.suite?.name === 'movie-dw' && (page === 'compare' || page === 'coverage')
                  ? currentCase
                  : undefined
              )
            }
          >
            <Sparkles size={18} />
            AI 写查询
          </button>
        </div>
      </div>
    </header>
  );
}
function PageTitle() {
  const { page, open, p, run } = useApp();
  return (
    <div className="title-row">
      <div className="page-title">
        <h1>{pages[page][0]}</h1>
        <i />
        <span className="b-dataset">{p.dataset.name === 'movie-dw' ? '电影数据仓库' : p.dataset.name}</span>
        {['report', 'compare', 'coverage', 'rules', 'tests'].includes(page) && <RunPicker />}
      </div>
      <div className="row actions">
        {run && ['report', 'rules'].includes(page) && (
          <button className="btn" onClick={() => open('export')}>
            <Download />
            导出报告
          </button>
        )}
        {p.suites.length > 0 && ['report', 'runs'].includes(page) && (
          <button className="btn primary" onClick={() => open('run')}>
            <Plus />
            新建测试
          </button>
        )}
      </div>
    </div>
  );
}

function Workspace({ detail }) {
  const { p, run, page, open, go, notify, active, select, selectRun, openRun } = useApp();
  const [evaluating, setEvaluating] = useState(false);
  const evaluate = async () => {
    setEvaluating(true);
    try {
      await p.evaluateGate(run.runId);
      notify('验收结果已更新', 'success');
    } catch (err) {
      notify(err.message, 'error');
    } finally {
      setEvaluating(false);
    }
  };
  async function patch(issue, status) {
    try {
      await p.patchIssue(issue.issueId, status);
      notify('问题状态已更新', 'success');
    } catch (e) {
      notify(e.message, 'error');
    }
  }
  if (p.loading || (!p.ready && !p.error))
    return (
      <div className="loading" role="status">
        正在读取测试数据…
      </div>
    );
  if (p.error)
    return (
      <Empty title="暂时无法读取数据" sub={p.error}>
        <button className="btn" onClick={p.reload}>
          重试
        </button>
      </Empty>
    );
  const initialIssue = p.issues.find((i) => i.issueId === Number(detail))?.id;
  const noData = !run && !['issues', 'graph', 'coverage'].includes(page);
  return (
    <>
      {['report', 'runs', 'compare', 'coverage'].includes(page) && <PageTitle />}
      {noData ? (
        <Empty
          title="暂无测试记录"
          sub={p.suites.length ? '新建测试后可在这里查看结果。' : '请先导入测试数据包。'}
        >
          <button className="btn" onClick={() => open('data')}>
            数据管理
          </button>
        </Empty>
      ) : (
        <>
          {page === 'report' && <Report key={run.runId} />}
          {page === 'runs' && <Records />}
          {page === 'compare' && (p.cases.length ? <Compare /> : <Empty title="暂无用例" />)}
          {page === 'coverage' &&
            (p.cases.length ? (
              <Coverage />
            ) : (
              <Empty title="暂无用例">
                <button className="btn" onClick={() => open('data')}>
                  数据管理
                </button>
              </Empty>
            ))}
          {['rules', 'issues', 'graph'].includes(page) && (
            <div className="support">
              {page !== 'graph' && <RunPicker />}
              {page === 'rules' && (
                <Evidence
                  key={run.runId}
                  run={run}
                  assertions={p.assertions}
                  gate={p.gate}
                  evaluating={evaluating}
                  onEvaluate={evaluate}
                  onIssue={(id) => go('issues/' + (p.issues.find((i) => i.id === id)?.issueId ?? ''))}
                  onRegister={(id) => {
                    select(id);
                    go(id ? 'issues/new' : 'issues/create');
                  }}
                  notify={notify}
                  onNavigate={go}
                />
              )}
              {page === 'issues' && (
                <Findings
                  key={detail}
                  items={p.issues}
                  cases={p.cases}
                  startCreating={detail === 'create'}
                  initialCase={detail === 'new' ? active : null}
                  initialIssue={initialIssue}
                  run={run}
                  onPatch={patch}
                  onCreate={async (data) => {
                    const created = await p.createIssue(data);
                    notify('问题已登记', 'success');
                    return created;
                  }}
                  notify={notify}
                />
              )}
              {page === 'graph' && (
                <>
                  <button className="link" onClick={() => go('coverage')}>
                    ← 返回覆盖分析
                  </button>
                  <Lineage
                    caseCatalog={p.cases}
                    dataset={p.dataset}
                    engines={p.engines}
                    initialRuns={p.runs.filter((r) => r.suiteId === p.suite?.id)}
                    issues={p.issues}
                    initialCase={active}
                    coverage={p.coverage}
                    onLoadImpact={p.fetchImpact}
                    onFetchMermaid={p.fetchMermaid}
                    notify={notify}
                    onSelectCase={select}
                    onNavigate={(target, id) => {
                      if (id && p.runs.some((r) => r.runId === Number(id))) selectRun(Number(id));
                      go(target);
                    }}
                    onOpenRun={openRun}
                  />
                </>
              )}
            </div>
          )}
        </>
      )}
    </>
  );
}
export default function App() {
  const p = usePlatform(),
    { runs, selectedRun: run, cases, selectedResults: rows } = p;
  const [hash, navigate] = useState(location.hash);
  const [route, detail] = hash.slice(1).split('/');
  const page =
    (Object.hasOwn(aliases, route) ? aliases[route] : null) ||
    (keys.includes(route) && route !== 'data' ? route : 'report');
  const [toast, setToast] = useState(null),
    [modal, show] = useState(null),
    [chosen, select] = useState(null);
  const [refreshing, setRefreshing] = useState(false),
    [pending, setPending] = useState(false);
  const open = (kind, id) => show({ kind, id }),
    close = () => show(null);
  const notify = (message, tone = 'info') => setToast({ message, tone, id: Date.now() });
  useEffect(() => {
    if (toast) {
      const t = setTimeout(() => setToast(null), 3800);
      return () => clearTimeout(t);
    }
  }, [toast]);
  useEffect(() => {
    function update() {
      navigate(location.hash);
      show(location.hash === '#data' ? { kind: 'data' } : null);
      window.scrollTo(0, 0);
    }
    update();
    window.addEventListener('hashchange', update);
    return () => window.removeEventListener('hashchange', update);
  }, []);
  useEffect(() => {
    document.title = pages[page][0] + ' · DataTrust';
  }, [page]);
  const go = (target) => {
    close();
    location.hash = aliases[target] || target;
    window.scrollTo(0, 0);
  };
  const matches = (id) => rows.filter((r) => r.caseId === id),
    failed = (id) => matches(id).some(problem);
  const current = cases.find((c) => c.id === chosen) || cases.find((c) => failed(c.id)) || cases[0],
    active = current?.id;
  const compare = (id) => {
    select(id);
    go('compare');
  };
  function selectRun(id, home = false) {
    p.setSelectedRunId(id);
    close();
    if (home) go('report');
  }
  function openRun(id) {
    const m = runs.find((r) => r.runId === Number(id) || r.id === id);
    if (m) {
      selectRun(m.runId);
      open('record');
    } else notify('当前列表中没有这次运行', 'error');
  }
  const engines = p.engines.map((e) => e.id),
    groups = buildGroups(engines, rows, cases);
  const prev = runs.slice(runs.indexOf(run) + 1).find((r) => r.suiteId === run?.suiteId && finished(r));
  async function refresh() {
    setRefreshing(true);
    try {
      await p.refresh();
    } finally {
      setRefreshing(false);
    }
  }
  async function create(data) {
    setPending(true);
    try {
      await p.createRun(data);
      select(null);
      go('report');
      notify('已提交测试，结果将自动更新');
    } catch (e) {
      notify(e.message, 'error');
    } finally {
      setPending(false);
    }
  }
  async function download(format) {
    setPending(true);
    try {
      await exportReport(run.runId, format);
      close();
    } catch (e) {
      notify(e.message, 'error');
    } finally {
      setPending(false);
    }
  }
  const context = {
    p,
    run,
    runs,
    cases,
    rows,
    engines,
    groups,
    prev,
    active,
    current,
    select,
    matches,
    failed,
    compare,
    selectRun,
    openRun,
    open,
    close,
    go,
    notify,
    page,
    refreshing,
    refresh
  };
  return (
    <PlatformContext.Provider value={context}>
      <div className="app b journal">
        <Header />
        <main>
          <Workspace detail={detail} />
        </main>
        <div className="support">
          {modal?.kind === 'run' && (
            <NewRunModal
              open
              onClose={close}
              onCreate={create}
              suites={p.suites}
              latestRun={runs[0]}
              busy={pending}
            />
          )}
          {modal?.kind === 'data' && (
            <PackPanel
              open
              onClose={close}
              packs={p.packs}
              onRefresh={p.loadPacks}
              onImport={p.importPack}
              notify={notify}
            />
          )}
          {modal?.kind === 'record' && p.ready && (
            <RunDrawer
              run={run}
              rows={p.runRows}
              caseCatalog={cases}
              engines={p.engines}
              onClose={close}
              notify={notify}
              onNavigate={go}
            />
          )}
          {modal?.kind === 'draft' && (
            <Drawer open onClose={close} title="AI 写查询" sub="DeepSeek" width={560}>
              <QueryDraft seed={cases.find((c) => c.id === modal.id)} />
            </Drawer>
          )}
          {modal?.kind === 'export' && run && (
            <Modal open onClose={close} title={'导出测试报告 #' + run.runId} width={380}>
              <div className="row">
                {['json', 'md'].map((f) => (
                  <button key={f} className="btn" disabled={pending} onClick={() => download(f)}>
                    <Download size={16} />
                    {f === 'md' ? 'Markdown' : 'JSON'}
                  </button>
                ))}
              </div>
            </Modal>
          )}
          <Toast toast={toast} />
        </div>
      </div>
    </PlatformContext.Provider>
  );
}
