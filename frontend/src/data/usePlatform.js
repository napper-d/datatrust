import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import * as api from '../api/client.js';
import { ENGINES, engineMeta } from './uiConfig.js';
import {
  toAssertions,
  toCaseCatalog,
  toDataset,
  toDiffs,
  toEngineStatus,
  toGate,
  toIssue,
  toRun,
  toRunRows,
  toTrend
} from './adapters.js';

const POLL_MS = 4000;

/**
 * 平台数据入口：负责加载套件、运行、问题，以及当前选中运行的证据。
 * 页面只拿映射后的视图对象，不直接接触后端字段。
 */
export function usePlatform() {
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [packs, setPacks] = useState([]);
  const [suites, setSuites] = useState([]);
  const [catalog, setCatalog] = useState(null);
  const [suiteNonce, reloadSuite] = useState(0);
  const [runs, setRuns] = useState([]);
  const [issues, setIssues] = useState([]);
  const [coverage, setCoverage] = useState(null);
  const [selectedRunId, setSelectedRunId] = useState(null);
  const [details, setDetails] = useState(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailNonce, setDetailNonce] = useState(0);
  const suiteIdRef = useRef(null);
  const selectedRef = useRef(null);
  selectedRef.current = selectedRunId;
  const runsRef = useRef(runs);
  runsRef.current = runs;

  const loadPacks = useCallback(async () => {
    const list = await api.listPacks().catch(() => []);
    setPacks(list);
    return list;
  }, []);

  const loadSuite = useCallback(async () => {
    let list = await api.listSuites();
    if (!list.length) {
      // 首次启动：导入磁盘上唯一的那个 pack。不猜名字，没有 pack 就保持空态。
      const available = await loadPacks();
      const target = available.length === 1 ? available[0].id : null;
      if (target) {
        await api.importSuite(target);
        list = await api.listSuites();
      }
    }
    setSuites(list);
    reloadSuite((n) => n + 1);
  }, [loadPacks]);

  const loadCoverage = useCallback(async (suiteId) => {
    if (suiteId == null) {
      setCoverage(null);
      return null;
    }
    const data = await api.getLineageCoverage(suiteId).catch(() => null);
    if (suiteIdRef.current === suiteId) setCoverage(data);
    return data;
  }, []);

  const loadRuns = useCallback(async () => {
    const list = await api.listRuns(20);
    const mapped = list.map(toRun);
    setRuns(mapped);
    return mapped;
  }, []);

  const loadIssues = useCallback(async () => {
    const list = await api.listIssues();
    const mapped = await Promise.all(
      list.map(async (item) => {
        try {
          return toIssue(item, await api.getIssueEvents(item.id));
        } catch {
          return toIssue(item);
        }
      })
    );
    setIssues(mapped);
    return mapped;
  }, []);

  const refresh = useCallback(async () => {
    try {
      const [runList] = await Promise.all([loadRuns(), loadIssues(), loadCoverage(suiteIdRef.current)]);
      setSelectedRunId((current) => {
        if (current != null && runList.some((run) => run.runId === current)) return current;
        return runList[0]?.runId ?? null;
      });
      setDetailNonce((n) => n + 1);
      setError(null);
    } catch (err) {
      setError(err.message ?? String(err));
    }
  }, [loadRuns, loadIssues, loadCoverage]);

  const bootstrap = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      await loadPacks();
      await loadSuite();
      await refresh();
    } catch (err) {
      setError(err.message ?? String(err));
    } finally {
      setLoading(false);
    }
  }, [loadPacks, loadSuite, refresh]);

  useEffect(() => {
    bootstrap();
  }, [bootstrap]);

  const selectedRun = runs.find((run) => run.runId === selectedRunId) ?? runs[0] ?? null;
  const suite = suites.find((item) => item.id === selectedRun?.suiteId) ?? suites[0] ?? null;
  const suiteId = suite?.id;

  useEffect(() => {
    let cancelled = false;
    suiteIdRef.current = suiteId;
    setCoverage(null);
    if (suiteId != null) {
      loadCoverage(suiteId);
      api
        .listSuiteCases(suiteId)
        .then((rows) => {
          if (!cancelled) setCatalog({ suiteId, rows: toCaseCatalog(rows) });
        })
        .catch((err) => {
          if (!cancelled) setError(err.message);
        });
    }
    return () => {
      cancelled = true;
    };
  }, [suiteId, suiteNonce, loadCoverage]);

  // 选中运行后加载它的结果、差异、断言与 Gate。
  useEffect(() => {
    if (selectedRunId == null) {
      setDetails(null);
      return undefined;
    }
    let cancelled = false;
    setDetailLoading(true);
    (async () => {
      try {
        const hasGate = runsRef.current.some(
          (run) => run.runId === selectedRunId && run.gate && run.gate !== 'PENDING'
        );
        const [results, diffs, assertions, gate] = await Promise.all([
          api.getRunResults(selectedRunId),
          api.getRunDiff(selectedRunId),
          api.getRunAssertions(selectedRunId),
          // 没有 Gate 结论时不发请求，避免控制台出现无意义的 404。
          hasGate ? api.getGate(selectedRunId) : Promise.resolve(null)
        ]);
        if (cancelled) return;
        setDetails({ runId: selectedRunId, results, diffs, assertions, gate });
      } catch (err) {
        if (!cancelled) setError(err.message ?? String(err));
      } finally {
        if (!cancelled) setDetailLoading(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [selectedRunId, detailNonce, selectedRun?.gate]);

  // 查询结束与断言、验收结论落库之间有时间差，等待本轮收尾再停止。
  useEffect(() => {
    const active = runs.some(
      (run) =>
        ['RUNNING', 'PENDING'].includes(run.status) ||
        (run.status === 'COMPLETED' &&
          run.gate === 'PENDING' &&
          Date.now() - Date.parse(run.finishedAt) < 120000)
    );
    if (!active) return undefined;
    const timer = window.setInterval(() => {
      refresh();
    }, POLL_MS);
    return () => window.clearInterval(timer);
  }, [runs, refresh]);

  const fetchImpact = useCallback(async (nodeKey, maxDepth = 6) => {
    if (!nodeKey) return null;
    return api.getLineageImpact(nodeKey, maxDepth).catch(() => null);
  }, []);

  const fetchMermaid = useCallback(async () => {
    if (suiteIdRef.current == null) return '';
    return api.getLineageMermaid(suiteIdRef.current).catch(() => '');
  }, []);

  const createRun = useCallback(
    async (payload) => {
      const created = await api.createRun({
        suiteId: payload.suiteId ?? suiteIdRef.current,
        trigger: String(payload.trigger ?? 'manual').toUpperCase(),
        contractVersion: payload.contractVersion,
        sutBuild: payload.sutBuild,
        sutCommit: payload.sutCommit
      });
      await refresh();
      setSelectedRunId(created.id);
      return toRun(created);
    },
    [refresh]
  );

  const patchIssue = useCallback(
    async (issueId, status) => {
      await api.patchIssue(issueId, { status, actor: 'M1', note: `UI 流转到 ${status}` });
      await loadIssues();
      if (selectedRef.current != null) {
        setDetailNonce((value) => value + 1);
      }
    },
    [loadIssues]
  );

  const createIssue = useCallback(
    async (payload) => {
      const created = await api.createIssue({
        title: payload.title,
        severity: payload.severity,
        caseId: payload.caseId || null,
        engine: payload.engine || null,
        description: payload.description,
        runId: payload.runId ?? null,
        actor: 'M1'
      });
      await loadIssues();
      return created;
    },
    [loadIssues]
  );

  const evaluateGate = useCallback(
    async (runId) => {
      const gate = await api.evaluateGate(runId);
      await Promise.all([loadIssues(), loadRuns(), loadCoverage(suiteIdRef.current)]);
      setDetails((current) => (current && current.runId === runId ? { ...current, gate } : current));
      return gate;
    },
    [loadIssues, loadRuns, loadCoverage]
  );

  const importPack = useCallback(
    async (packId) => {
      const result = await api.importSuite(packId);
      await Promise.all([loadPacks(), loadSuite()]);
      await loadCoverage(suiteIdRef.current);
      await refresh();
      return result;
    },
    [loadPacks, loadSuite, loadCoverage, refresh]
  );

  const caseCatalog = catalog?.suiteId === suiteId ? (catalog?.rows ?? []) : [];
  const dataset = useMemo(
    () => toDataset(suite, caseCatalog, selectedRun),
    [suite, caseCatalog, selectedRun]
  );
  const trend = useMemo(() => toTrend(runs), [runs]);

  const selectedResults = details?.runId === selectedRunId ? details.results : [];
  const selectedDiffs = useMemo(
    () => toDiffs(details?.runId === selectedRunId ? details.diffs : []),
    [details, selectedRunId]
  );
  const selectedAssertions = useMemo(
    () =>
      toAssertions(
        selectedResults,
        details?.runId === selectedRunId ? details.assertions : [],
        caseCatalog,
        issues
      ),
    [selectedResults, details, selectedRunId, caseCatalog, issues]
  );
  const selectedGate = useMemo(
    () => toGate(details?.runId === selectedRunId ? details.gate : null, selectedRun),
    [details, selectedRunId, selectedRun]
  );
  const runRows = useMemo(() => toRunRows(selectedResults), [selectedResults]);

  const engines = useMemo(() => {
    const status = new Map(toEngineStatus(selectedResults).map((item) => [item.id, item]));
    const ids = [...new Set([...caseCatalog.flatMap((c) => c.engines), ...status.keys()])];
    return (ids.length ? ids : ENGINES.map((e) => e.id)).map((id) => {
      const live = status.get(id);
      const meta = engineMeta(id);
      return {
        ...meta,
        mode: live?.mode ?? 'PENDING',
        status: live?.status ?? 'DOWN',
        latency: live?.latency ?? '—'
      };
    });
  }, [selectedResults, caseCatalog]);

  return {
    loading,
    detailLoading,
    ready:
      (!suite || suite.id === catalog?.suiteId) && (!selectedRun || details?.runId === selectedRun.runId),
    ruleRows: details?.runId === selectedRunId ? details.assertions : [],
    error,
    packs,
    loadPacks,
    importPack,
    suites,
    suite,
    cases: caseCatalog,
    runs,
    issues,
    dataset,
    trend,
    engines,
    coverage,
    fetchImpact,
    fetchMermaid,
    selectedRun,
    selectedRunId,
    setSelectedRunId,
    selectedResults,
    runRows,
    diffs: selectedDiffs,
    assertions: selectedAssertions,
    gate: selectedGate,
    refresh,
    reload: bootstrap,
    createRun,
    patchIssue,
    createIssue,
    evaluateGate
  };
}
