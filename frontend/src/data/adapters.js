// 把后端 DTO 映射成页面使用的视图形状。
// 页面只关心“显示什么”，不关心 API 的字段命名；所有降级都在这里集中处理。

const OWNER_BY_ENGINE = {
  postgres: 'M2',
  hive: 'M3',
  neo4j: 'M4'
};

const pad = (value, size = 2) => String(value).padStart(size, '0');

export function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(
    date.getHours()
  )}:${pad(date.getMinutes())}`;
}

export function formatDuration(start, end) {
  if (!start || !end) return '—';
  const ms = new Date(end).getTime() - new Date(start).getTime();
  if (!Number.isFinite(ms) || ms < 0) return '—';
  const seconds = Math.round(ms / 1000);
  if (seconds < 60) return `${seconds}s`;
  return `${Math.floor(seconds / 60)}m ${pad(seconds % 60)}s`;
}

export function runLabel(id) {
  return id == null ? '—' : `RUN-${pad(id, 4)}`;
}

export function issueLabel(id) {
  return id == null ? '—' : `ISS-${pad(id, 3)}`;
}

// 运行状态回答「这次运行跑完了吗」，不回答「数据对不对」——后者是 Gate 的事。
// 所以 SUCCESS 显示「已完成」而不是「通过」，否则会出现「通过 + 阻断」并排的怪相。
function runStatus(status) {
  switch (String(status ?? '').toUpperCase()) {
    case 'SUCCESS':
      return 'COMPLETED';
    case 'FAILED':
      return 'FAILED';
    case 'CANCELLED':
      return 'CANCELLED';
    case 'RUNNING':
      return 'RUNNING';
    default:
      return 'PENDING';
  }
}

export function toRun(api) {
  return {
    id: runLabel(api.id),
    runId: api.id,
    suite: api.suiteName ? `${api.suiteName} / acceptance` : '—',
    suiteName: api.suiteName ?? '—',
    trigger: String(api.trigger ?? 'MANUAL').toLowerCase(),
    status: runStatus(api.status),
    rawStatus: api.status,
    gate: api.gate ?? 'PENDING',
    cases: api.totalCases ?? 0,
    completed: api.completedCases ?? 0,
    passed: api.passed ?? 0,
    failed: api.failed ?? 0,
    error: api.error ?? 0,
    passedCases: api.passedCases ?? 0,
    failedCases: api.failedCases ?? 0,
    errorCases: api.errorCases ?? 0,
    duration: formatDuration(api.startedAt ?? api.createdAt, api.finishedAt),
    startedAt: formatDateTime(api.startedAt ?? api.createdAt),
    createdAt: api.createdAt,
    finishedAt: api.finishedAt,
    contractVersion: api.contractVersion ?? '—',
    sutBuild: api.sutBuild ?? '—',
    sutCommit: api.sutCommit ?? '—',
    engines: api.engines ?? []
  };
}

export function toCaseCatalog(cases) {
  return cases.map((item) => ({
    id: item.queryId,
    title: item.title,
    tier: item.tier,
    severity: item.severity,
    engines: item.engines ?? [],
    owners: item.owners ?? [],
    output: item.output ?? [],
    golden: item.golden ?? '—',
    implementations: item.implementations ?? (item.engines ?? []).length,
    tables: item.tables ?? []
  }));
}

// 把逐条 test_result 汇总成“一个用例一行”，供运行抽屉与覆盖图使用。
export function toRunRows(results) {
  const grouped = new Map();
  for (const row of results) {
    if (!grouped.has(row.caseId)) grouped.set(row.caseId, []);
    grouped.get(row.caseId).push(row);
  }
  return [...grouped.entries()].map(([caseId, rows]) => {
    const entry = { id: caseId, rows: 0, ms: 0 };
    for (const row of rows) {
      entry[row.engine] = row.status;
      if (row.rowCount != null) entry.rows = Math.max(entry.rows, row.rowCount);
      entry.ms += row.elapsedMs ?? 0;
      if (!entry.evidenceSource) entry.evidenceSource = row.evidenceSource;
    }
    return entry;
  });
}

export function toIssue(api, events = []) {
  const detail = api.detail ?? {};
  const owner = detail.owner ?? OWNER_BY_ENGINE[api.engine] ?? '—';
  const manual = detail.source === 'manual';
  const contract = api.contractVersion ?? null;
  const lastRun = api.lastSeenRun == null ? null : runLabel(api.lastSeenRun);
  return {
    id: issueLabel(api.id),
    issueId: api.id,
    title: api.title,
    status: api.status,
    severity: api.severity,
    owner,
    engine: api.engine,
    caseId: api.caseId,
    source: manual ? 'manual' : 'auto',
    contractVersion: contract ?? '—',
    firstSeenRun: runLabel(api.firstSeenRun),
    lastSeenRun: lastRun ?? '—',
    meta:
      [contract ? `v${contract.split('@').pop()}` : null, lastRun ? lastRun.slice(-4) : null]
        .filter(Boolean)
        .join(' · ') || '人工登记',
    firstSeenAt: formatDateTime(api.createdAt),
    lastSeenAt: formatDateTime(api.updatedAt),
    description:
      detail.description ??
      (manual
        ? '人工登记的测试发现，未绑定运行结果。'
        : `运行 ${runLabel(api.lastSeenRun)} 中 ${api.caseId} 在 ${api.engine} 上的结果与 golden 不一致。`),
    impact: detail.impact ?? `${api.caseId} 的跨引擎一致性证据不完整。`,
    evidence: detail.evidence ?? (manual ? '人工登记' : `result#${detail.resultId ?? '—'}`),
    timeline: events.length
      ? events.map((event) => ({
          time: formatDateTime(event.createdAt),
          text: event.note ?? `${event.fromStatus ?? '—'} → ${event.toStatus}`,
          actor: event.actor ?? 'system'
        }))
      : [
          {
            time: formatDateTime(api.updatedAt ?? api.createdAt),
            text: manual ? '人工登记。' : `由 ${runLabel(api.firstSeenRun)} 自动登记。`,
            actor: manual ? 'manual' : 'system'
          }
        ]
  };
}

function summarize(value) {
  if (value == null) return '—';
  if (typeof value === 'object') {
    if ('value' in value) return String(value.value);
    if ('actual' in value) return String(value.actual);
    const text = JSON.stringify(value);
    return text.length > 60 ? `${text.slice(0, 60)}…` : text;
  }
  return String(value);
}

// 一致性证据来自 test_result（按用例聚合），可靠性证据来自 assertion_result。
export function toAssertions(runResults, assertionResults, cases, issues) {
  const out = [];
  const byCase = new Map();
  for (const row of runResults) {
    if (!byCase.has(row.caseId)) byCase.set(row.caseId, []);
    byCase.get(row.caseId).push(row);
  }

  for (const [caseId, rows] of byCase.entries()) {
    const meta = cases.find((item) => item.id === caseId);
    const statuses = rows.map((row) => row.status);
    const result = statuses.some((status) => status === 'FAIL' || status === 'ERROR')
      ? 'FAIL'
      : statuses.some((status) => status === 'WARN')
        ? 'WARN'
        : statuses.every((status) => status === 'PASS')
          ? 'PASS'
          : 'PENDING';
    const issue = issues.find((item) => item.caseId === caseId && item.status !== 'CLOSED');
    const engines = [...new Set(rows.map((row) => row.engine))];
    const maxRows = rows.reduce((best, row) => Math.max(best, row.rowCount ?? 0), 0);
    const worst = rows.find((row) => row.status === 'FAIL' || row.status === 'ERROR') ?? rows[0];
    out.push({
      id: `C-${caseId}`,
      layer: 'CONFORMANCE',
      type: 'QUERY_CONFORMANCE',
      category: '查询一致性',
      name: `${caseId} 跨引擎结果一致`,
      target: `${caseId} · ${meta?.title ?? caseId}`,
      severity: meta?.severity ?? 'HIGH',
      result,
      observed: `${maxRows} 行 · ${engines.length} 引擎`,
      threshold: '逐行一致',
      owner: OWNER_BY_ENGINE[worst?.engine] ?? meta?.owners?.[0] ?? '—',
      issue: issue?.id ?? null,
      detail:
        result === 'PASS'
          ? `${engines.join(' / ')} 归一化后逐行一致。`
          : `${engines.join(' / ')} 存在未通过结果，详见差异页。`,
      query: `compare(${caseId}, ${engines.join(', ')})`
    });
  }

  for (const assertion of assertionResults) {
    const issue = issues.find(
      (item) => item.caseId === assertion.ruleId || item.caseId === assertion.target
    );
    out.push({
      id: assertion.ruleId,
      layer: 'RELIABILITY',
      type: 'DATA_ASSERTION',
      category: '数据可靠性',
      name: assertion.ruleId,
      target: assertion.target,
      severity: assertion.severity,
      result: assertion.status,
      observed: summarize(assertion.actualValue),
      threshold: assertion.evidence?.threshold ?? '—',
      owner: 'M2',
      issue: issue?.id ?? null,
      scope: assertion.evidence?.scope ?? null,
      sampleSize: assertion.evidence?.sampleSize ?? null,
      ruleType: assertion.ruleType,
      detail:
        assertion.evidence?.message ??
        `${assertion.ruleType} 规则在 ${assertion.target} 上执行，结果 ${assertion.status}。`,
      query: assertion.evidence?.query ?? assertion.ruleType
    });
  }

  return out;
}

export function toGate(view, run) {
  if (!view) {
    return {
      status: 'PENDING',
      score: 0,
      label: '未评估',
      policy: '运行结束后由 GateEvaluator 自动评估；当前没有 Gate 结论。',
      decidedAt: '—',
      blockers: 0,
      high: 0,
      medium: 0,
      conformance: {
        passed: run?.passed ?? 0,
        total: (run?.passed ?? 0) + (run?.failed ?? 0) + (run?.error ?? 0)
      },
      reliability: { passed: 0, total: 0 },
      reasons: []
    };
  }
  const reasons = view.reasons ?? [];
  const counts = view.counts ?? {};
  return {
    status: view.decision,
    score: view.score ?? 0,
    label: view.label ?? view.decision,
    policy: reasons.length ? reasons.map((reason) => reason.message).join('；') : '全部用例通过。',
    decidedAt: formatDateTime(view.decidedAt),
    blockers: counts.BLOCKER ?? 0,
    high: reasons.filter((reason) => reason.severity === 'BLOCKER').length,
    medium: reasons.filter((reason) => reason.severity === 'WARNING').length,
    conformance: view.conformance ?? { passed: 0, total: 0 },
    reliability: view.reliability ?? { passed: 0, total: 0 },
    reasons
  };
}

// 差异契约：后端按用例聚合 golden 与各引擎的 actual 行，返回 {caseId, title, diff}。
// 这里对缺失字段做降级，保证没有差异或引擎不可用时页面能显示空态而不是崩溃。
export function toDiffs(apiDiffs, run, cases) {
  if (!apiDiffs?.length) return [];
  const byCase = new Map();
  for (const item of apiDiffs) {
    if (!byCase.has(item.caseId)) byCase.set(item.caseId, []);
    byCase.get(item.caseId).push(item);
  }

  return [...byCase.entries()]
    .map(([caseId, items]) => {
      const meta = cases.find((item) => item.id === caseId);
      const raw = items.find((item) => item.diff && Object.keys(item.diff).length > 0)?.diff ?? {};
      const summary = raw.summary ?? {};
      const hasDiff =
        (raw.rows?.length ?? 0) > 0 ||
        (summary.missing ?? 0) + (summary.extra ?? 0) + (summary.mismatch ?? 0) > 0;
      if (!hasDiff) return null;
      const rows = (raw.rows ?? []).map((row, index) => ({
        id: row.key ?? row.id ?? `${caseId}-${index}`,
        title: row.title ?? row.key ?? caseId,
        year: row.year ?? null,
        status: row.status ?? 'MISMATCH',
        note: row.note ?? '',
        owner: row.owner ?? OWNER_BY_ENGINE[items[0].engine] ?? '—',
        issue: row.issue ?? null,
        golden: row.golden ?? null,
        postgres: row.postgres ?? null,
        hive: row.hive ?? null,
        neo4j: row.neo4j ?? null
      }));
      return {
        caseId,
        title: meta?.title ?? caseId,
        keyword: raw.keyword ?? '',
        keyColumns: raw.key ?? [],
        runId: run?.id ?? '—',
        contract: {
          version: run?.contractVersion ?? '—',
          clause: `${caseId} · ${meta?.title ?? caseId}`,
          golden: meta?.golden ?? '—',
          goldenVersion: raw.goldenVersion ?? '—'
        },
        impls: Object.fromEntries(
          (meta?.engines ?? []).map((engine) => [
            engine,
            raw.impls?.[engine] ??
              `packs/${run?.suiteName ?? 'pack'}/queries/${engine}/${caseId}.${engine === 'neo4j' ? 'cypher' : 'sql'}`
          ])
        ),
        summary: raw.summary ?? {
          matched: 0,
          missing: 0,
          extra: 0,
          mismatch: 0,
          total: rows.length
        },
        rules: raw.rules ?? ['数值容差 1e-6', '字符串 trim + lower', '按契约 order 排序'],
        rows
      };
    })
    .filter(Boolean);
}

export function toTrend(runs) {
  return runs
    .slice(0, 8)
    .slice()
    .reverse()
    .map((run) => ({
      run: run.id.slice(-4),
      rate: run.cases ? Math.round((run.passedCases / run.cases) * 100) : 0
    }));
}

export function toDataset(suite, cases, latestRun) {
  const implementations = cases.reduce((total, item) => total + item.engines.length, 0);
  return {
    name: suite?.name ?? '—',
    label: suite?.name ?? '—',
    cases: cases.length,
    engines: new Set(cases.flatMap((item) => item.engines)).size,
    implementations,
    contractVersion: suite ? `${suite.name}@${suite.version}` : '—',
    sutBuild: latestRun?.sutBuild ?? '—',
    sutCommit: latestRun?.sutCommit ?? '—',
    updatedAt: formatDateTime(suite?.createdAt)
  };
}

export function toEngineStatus(results) {
  const byEngine = new Map();
  for (const row of results) {
    if (!byEngine.has(row.engine)) byEngine.set(row.engine, []);
    byEngine.get(row.engine).push(row);
  }
  return [...byEngine.entries()].map(([engine, rows]) => ({
    id: engine,
    mode: rows.some((row) => row.evidenceSource === 'RECORDED') ? 'FIXTURE' : 'LIVE',
    status: rows.some((row) => row.status === 'ERROR') ? 'DOWN' : 'UP',
    latency:
      rows.length > 0
        ? `${Math.round(rows.reduce((total, row) => total + (row.elapsedMs ?? 0), 0) / rows.length)} ms`
        : '—'
  }));
}
