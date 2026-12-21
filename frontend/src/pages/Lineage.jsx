import { useEffect, useMemo, useState } from 'react';
import Icon from '../components/Icon.jsx';
import { Badge, Card, Empty, Field, PageHead, StatusBadge } from '../components/ui.jsx';

const NODE_W = 138;
const NODE_H = 54;
const COL_GAP = 30;
const PAD_X = 16;
const ROW_GAP = 20;
const MIN_WIDTH = 860;
const ENGINE_ORDER = ['postgres', 'hive', 'neo4j'];
const COLUMN_KINDS = ['contract', 'impl', 'run', 'diff', 'finding', 'gate'];

const KIND_COLOR = {
  contract: '#4f46e5',
  impl: '#2563eb',
  run: '#475569',
  diff: '#d97706',
  finding: '#dc2626',
  gate: '#059669',
  table: '#64748b'
};

const LAYERS = [
  { label: '契约', color: '#4f46e5' },
  { label: '查询实现', color: '#2563eb' },
  { label: '运行', color: '#475569' },
  { label: '差异', color: '#d97706' },
  { label: '发现', color: '#dc2626' },
  { label: 'Gate', color: '#059669' }
];

// 剪贴板 API 被浏览器权限拦住时的兜底：用临时 textarea + execCommand('copy')。
function fallbackCopy(text) {
  const area = document.createElement('textarea');
  area.value = text;
  area.setAttribute('readonly', '');
  area.style.position = 'fixed';
  area.style.opacity = '0';
  document.body.appendChild(area);
  area.select();
  let ok = false;
  try {
    ok = document.execCommand('copy');
  } catch {
    ok = false;
  }
  document.body.removeChild(area);
  return ok;
}

// 覆盖矩阵与证据链共用的状态文案：把「没实现」和「有实现但没结果」分开。
function statusText(status) {
  if (status === 'PENDING') return '未执行';
  if (status === 'SKIPPED') return '已跳过';
  if (status === 'MISSING') return '未声明';
  return undefined;
}

function overallStatus(cells) {
  if (!cells) return 'PENDING';
  const covered = Object.values(cells).filter((cell) => cell?.covered);
  if (!covered.length) return 'MISSING';
  const statuses = covered.map((cell) => cell.status);
  if (statuses.includes('ERROR')) return 'ERROR';
  if (statuses.includes('FAIL')) return 'FAIL';
  if (statuses.includes('WARN')) return 'WARN';
  if (statuses.every((status) => status === 'PASS')) return 'PASS';
  if (statuses.includes('PENDING')) return 'PENDING';
  if (statuses.includes('SKIPPED')) return 'SKIPPED';
  return 'PENDING';
}

function truncate(text, length) {
  const value = String(text ?? '');
  return value.length > length ? `${value.slice(0, length)}…` : value;
}

function parseKey(key) {
  const value = String(key ?? '');
  const index = value.indexOf(':');
  if (index < 0) return { kind: '', name: value };
  return { kind: value.slice(0, index), name: value.slice(index + 1) };
}

function buildNode(view, engines) {
  const { kind, name } = parseKey(view.key);
  const meta = view.metadata ?? {};
  let title = view.label || view.key;
  let sub = '';
  switch (kind) {
    case 'contract':
      title = `${name} 契约`;
      sub = truncate(meta.title ?? name, 13);
      break;
    case 'impl': {
      const engine = name.split(':')[1] ?? name;
      const engineName = engines.find((item) => item.id === engine)?.name ?? engine;
      title = engineName;
      sub = truncate(`${meta.file ?? ''} · ${statusText(meta.status) ?? meta.status ?? ''}`, 20);
      break;
    }
    case 'run': {
      const runId = meta.runId ?? name.split(':')[0];
      title = String(view.label ?? name)
        .replace(/^#\d+\s*/, '#')
        .replace(/\s+(PASS|FAIL|ERROR|SKIPPED|PENDING|RUNNING)$/, '');
      sub = truncate(`结果 #${meta.resultId ?? name.split(':')[1]} · ${meta.status ?? ''}`, 20);
      break;
    }
    case 'diff':
      title = `差异 #${meta.resultId ?? name}`;
      sub = truncate(view.label ?? '', 20);
      break;
    case 'finding':
      title = `发现 #${name}${meta.source === 'manual' ? ' · 人工' : ''}`;
      sub = truncate(view.label ?? '', 13);
      break;
    case 'gate':
      title = `Gate #${meta.runId ?? name}`;
      sub = meta.decision ?? view.label ?? '';
      break;
    case 'table':
      title = name;
      sub = '背景输入';
      break;
    default:
      title = truncate(view.label ?? view.key, 18);
  }
  return { key: view.key, kind, name, label: view.label, metadata: meta, title, sub };
}

function layoutGraph(nodes) {
  const columns = new Map(COLUMN_KINDS.map((kind) => [kind, []]));
  for (const node of nodes) {
    const column = columns.get(node.kind);
    if (column) column.push(node);
  }
  columns.get('impl').sort((left, right) => {
    const leftEngine = left.name.split(':')[1] ?? '';
    const rightEngine = right.name.split(':')[1] ?? '';
    return (
      ENGINE_ORDER.indexOf(leftEngine) - ENGINE_ORDER.indexOf(rightEngine) ||
      left.name.localeCompare(right.name)
    );
  });

  const nonEmpty = COLUMN_KINDS.filter((kind) => columns.get(kind).length > 0);
  const maxRows = Math.max(1, ...nonEmpty.map((kind) => columns.get(kind).length));
  const contentHeight = maxRows * NODE_H + (maxRows - 1) * ROW_GAP;
  const height = Math.max(230, contentHeight + 72);
  const contentWidth = PAD_X * 2 + nonEmpty.length * NODE_W + Math.max(0, nonEmpty.length - 1) * COL_GAP;
  const width = Math.max(MIN_WIDTH, contentWidth);
  const offsetX = (width - contentWidth) / 2;

  const positioned = [];
  const nodeMap = {};
  nonEmpty.forEach((kind, columnIndex) => {
    const list = columns.get(kind);
    const totalHeight = list.length * NODE_H + (list.length - 1) * ROW_GAP;
    const startY = (height - totalHeight) / 2;
    list.forEach((node, rowIndex) => {
      const placed = {
        ...node,
        x: offsetX + PAD_X + columnIndex * (NODE_W + COL_GAP),
        y: startY + rowIndex * (NODE_H + ROW_GAP),
        w: NODE_W,
        h: NODE_H,
        accent: KIND_COLOR[node.kind] ?? '#64748b'
      };
      positioned.push(placed);
      nodeMap[node.key] = placed;
    });
  });
  return { nodes: positioned, nodeMap, width, height };
}

function edgePath(from, to) {
  if (to.x >= from.x + from.w) {
    const x1 = from.x + from.w;
    const y1 = from.y + from.h / 2;
    const x2 = to.x;
    const y2 = to.y + to.h / 2;
    return `M ${x1} ${y1} C ${x1 + 46} ${y1}, ${x2 - 46} ${y2}, ${x2} ${y2}`;
  }
  const x1 = from.x + from.w / 2;
  const y1 = from.y + from.h;
  const x2 = to.x + to.w / 2;
  const y2 = to.y;
  return `M ${x1} ${y1} C ${x1} ${y1 + 26}, ${x2} ${y2 - 26}, ${x2} ${y2}`;
}

function CoverageBadge({ cell }) {
  if (!cell?.covered) return <Badge tone="gray">未声明</Badge>;
  return <StatusBadge status={cell.status} dot={false} label={statusText(cell.status)} />;
}

function gateLabel(key) {
  return key.startsWith('gate:') ? `Gate #${key.slice('gate:'.length)}` : key;
}

export default function Lineage(props) {
  if (!props.caseCatalog.length) {
    return (
      <div className="page">
        <PageHead eyebrow="治理 · 覆盖与影响" title="覆盖" sub="先导入套件。" />
        <Card>
          <Empty
            icon="branch"
            title="还没有可展示的契约"
            sub="导入 suite.yaml 后，这里会按契约 → 实现 → 运行 → 差异 → 发现 → Gate 展开证据链。"
          />
        </Card>
      </div>
    );
  }
  return <LineageView {...props} />;
}

function LineageView({
  caseCatalog,
  dataset,
  engines,
  initialRuns,
  issues,
  coverage,
  onLoadImpact,
  onFetchMermaid,
  notify,
  onNavigate,
  onOpenRun
}) {
  const defaultCaseId = useMemo(
    () => (caseCatalog.some((item) => item.id === 'B05') ? 'B05' : caseCatalog[0].id),
    [caseCatalog]
  );
  const [selectedCaseId, setSelectedCaseId] = useState(defaultCaseId);
  const [selectedKey, setSelectedKey] = useState(`contract:${defaultCaseId}`);
  const [graphImpact, setGraphImpact] = useState(null);
  const [graphLoading, setGraphLoading] = useState(false);
  const [nodeImpact, setNodeImpact] = useState(null);
  const [copying, setCopying] = useState(false);

  const rootKey = `contract:${selectedCaseId}`;
  const contract = caseCatalog.find((item) => item.id === selectedCaseId) ?? caseCatalog[0];
  const latestRun = initialRuns[0] ?? null;
  const cells = coverage?.cells ?? {};
  const matrixEngines = coverage?.engines?.length ? coverage.engines : ENGINE_ORDER;
  const contractIds = coverage?.contracts?.length
    ? coverage.contracts
    : caseCatalog.map((item) => item.id);

  const issueFor = (name) =>
    issues.find((item) => String(item.issueId) === String(name));

  // 选中的契约变化（或覆盖数据刷新）时，向真实血缘接口取下游影响图。
  useEffect(() => {
    let cancelled = false;
    setGraphLoading(true);
    onLoadImpact(rootKey).then((data) => {
      if (cancelled) return;
      setGraphImpact(
        data ?? { root: rootKey, nodes: [], edges: [], truncated: false }
      );
      setGraphLoading(false);
    });
    return () => {
      cancelled = true;
    };
  }, [rootKey, coverage, onLoadImpact]);

  const graphData = graphImpact?.root === rootKey ? graphImpact : null;
  const isRootSelected = selectedKey === rootKey;

  // 选中节点后单独查它的下游影响，用于侧栏展示“影响谁”。
  useEffect(() => {
    if (isRootSelected) {
      setNodeImpact(graphData);
      return undefined;
    }
    let cancelled = false;
    setNodeImpact(null);
    onLoadImpact(selectedKey).then((data) => {
      if (!cancelled) setNodeImpact(data);
    });
    return () => {
      cancelled = true;
    };
  }, [selectedKey, isRootSelected, graphData, coverage, onLoadImpact]);

  const rootNode = useMemo(
    () => ({
      key: rootKey,
      kind: 'contract',
      name: contract.id,
      label: `${contract.id} 契约`,
      metadata: { title: contract.title },
      title: `${contract.id} 契约`,
      sub: truncate(contract.title, 13)
    }),
    [contract, rootKey]
  );

  const graphNodes = useMemo(() => {
    const list = [rootNode];
    for (const view of graphData?.nodes ?? []) {
      if (view.key === rootKey) continue;
      list.push(buildNode(view, engines));
    }
    return list;
  }, [rootNode, graphData, engines]);

  const layout = useMemo(() => layoutGraph(graphNodes), [graphNodes]);

  const edges = useMemo(
    () =>
      (graphData?.edges ?? [])
        .map((edge) => ({
          ...edge,
          from: layout.nodeMap[edge.from],
          to: layout.nodeMap[edge.to]
        }))
        .filter((edge) => edge.from && edge.to),
    [graphData, layout]
  );

  const graphFindings = useMemo(
    () => layout.nodes.filter((node) => node.kind === 'finding'),
    [layout]
  );
  const autoFindings = graphFindings.filter((node) => node.metadata.source !== 'manual');
  const manualFindings = graphFindings.filter((node) => node.metadata.source === 'manual');
  const implNodes = useMemo(
    () => layout.nodes.filter((node) => node.kind === 'impl'),
    [layout]
  );

  const selectedTable = selectedKey.startsWith('table:')
    ? selectedKey.slice('table:'.length)
    : null;
  const selectedNode =
    layout.nodeMap[selectedKey] ??
    (selectedTable
      ? {
          key: selectedKey,
          kind: 'table',
          name: selectedTable,
          label: selectedTable,
          metadata: {},
          title: selectedTable,
          sub: '背景输入'
        }
      : layout.nodeMap[rootKey]);
  const selectedType = selectedNode.kind;

  const contractCells = cells[contract.id] ?? {};
  const coveredEngines = coverage
    ? matrixEngines.filter((engine) => contractCells[engine]?.covered)
    : contract.engines ?? [];
  const overall = overallStatus(cells[contract.id]);

  const openByCase = useMemo(() => {
    const map = new Map();
    for (const issue of issues) {
      if (!['OPEN', 'FIXING'].includes(issue.status) || !issue.caseId) continue;
      map.set(issue.caseId, (map.get(issue.caseId) ?? 0) + 1);
    }
    return map;
  }, [issues]);
  const openFindings = issues.filter((item) => ['OPEN', 'FIXING'].includes(item.status));

  let coveredCount = 0;
  let executedCount = 0;
  for (const id of contractIds) {
    for (const engine of matrixEngines) {
      const cell = cells[id]?.[engine];
      if (cell?.covered) {
        coveredCount += 1;
        if (cell.resultId != null) executedCount += 1;
      }
    }
  }
  if (!coverage) {
    coveredCount = caseCatalog.reduce((total, item) => total + (item.engines?.length ?? 0), 0);
  }

  const selectCase = (caseId) => {
    setSelectedCaseId(caseId);
    setSelectedKey(`contract:${caseId}`);
  };

  const handleCopyMermaid = async () => {
    if (copying) return;
    setCopying(true);
    try {
      const text = await onFetchMermaid();
      if (!text) {
        notify('Mermaid 定义暂不可用', 'error');
        return;
      }
      if (navigator.clipboard?.writeText) {
        try {
          await navigator.clipboard.writeText(text);
          notify('Mermaid 定义已复制到剪贴板', 'success');
          return;
        } catch {
          // 继续走兜底复制
        }
      }
      if (fallbackCopy(text)) {
        notify('Mermaid 定义已复制到剪贴板', 'success');
      } else {
        notify('复制失败，请检查浏览器剪贴板权限', 'error');
      }
    } catch {
      notify('复制失败，请检查浏览器剪贴板权限', 'error');
    } finally {
      setCopying(false);
    }
  };

  const renderFindings = (list, emptyText) => {
    if (!list.length) return emptyText ? <p className="muted">{emptyText}</p> : null;
    return (
      <>
        {list.map((node) => {
          const issue = issueFor(node.name);
          return (
            <button
              type="button"
              className="lineage-issue"
              key={node.key}
              onClick={() => setSelectedKey(node.key)}
            >
              <span className="mono">{issue?.id ?? `#${node.name}`}</span>
              <span>{issue?.title ?? node.label}</span>
              <Icon name="chevronRight" size={14} />
            </button>
          );
        })}
      </>
    );
  };

  const renderSide = () => {
    if (selectedType === 'impl') {
      const [caseId, engine] = selectedNode.name.split(':');
      const meta = selectedNode.metadata;
      const engineInfo = engines.find((item) => item.id === engine);
      const engineName = engineInfo?.name ?? engine;
      const status = meta.status ?? 'PENDING';
      const relatedFindings =
        nodeImpact?.nodes?.filter((item) => item.kind === 'finding') ?? [];
      const hasDiff = (nodeImpact?.nodes ?? []).some((item) => item.kind === 'diff');
      const file = meta.file ?? `${caseId}.${engine === 'neo4j' ? 'cypher' : 'sql'}`;
      const implPath = String(meta.file ?? '').startsWith('queries/')
        ? `packs/${dataset.name}/${meta.file}`
        : `packs/${dataset.name}/queries/${engine}/${file}`;
      const contractEntry = caseCatalog.find((item) => item.id === caseId);
      return (
        <Card
          title={engineName}
          sub={`${caseId} · ${statusText(status) ?? status}`}
          actions={<StatusBadge status={status} dot={false} label={statusText(status)} />}
        >
          <div className="detail-block">
            <span className="detail-label">实现路径</span>
            <p className="mono detail-mono">{implPath}</p>
          </div>
          <div className="meta-grid">
            <Field label="契约">{caseId}</Field>
            <Field label="引擎模式">
              {engineInfo?.mode === 'FIXTURE' ? 'fixture 回放' : '实时连接'}
            </Field>
            <Field label="读取表">
              {contractEntry?.tables?.length ? contractEntry.tables.join('、') : '契约未声明'}
            </Field>
            <Field label="下游发现">{relatedFindings.length || '无'}</Field>
          </div>
          {relatedFindings.length > 0 && (
            <div className="lineage-issues">
              <span className="detail-label">下游发现</span>
              {renderFindings(relatedFindings)}
            </div>
          )}
          <div className="side-actions">
            {latestRun && (
              <button type="button" className="btn" onClick={() => onOpenRun(latestRun.id)}>
                <Icon name="play" size={15} />
                打开运行
              </button>
            )}
            {hasDiff && (
              <button type="button" className="btn primary" onClick={() => onNavigate('diff')}>
                <Icon name="columns" size={15} />
                查看差异
              </button>
            )}
          </div>
        </Card>
      );
    }

    if (selectedType === 'table') {
      const table = selectedNode.name;
      const downstream = nodeImpact?.nodes ?? [];
      const contracts = downstream.filter((node) => node.kind === 'contract');
      const counts = { impl: 0, run: 0, diff: 0, finding: 0, gate: 0 };
      for (const node of downstream) {
        if (node.kind in counts) counts[node.kind] += 1;
      }
      return (
        <Card
          title={table}
          sub="背景表 · 契约的逻辑输入"
          actions={<Badge tone="gray">背景</Badge>}
        >
          <div className="detail-block">
            <span className="detail-label">说明</span>
            <p>
              该表是契约声明的输入；影响分析只沿下游走，用来回答“改动这张表会影响哪些契约、实现和验收证据”。
            </p>
          </div>
          <div className="meta-grid">
            <Field label="下游契约">{contracts.length || '无'}</Field>
            <Field label="下游实现">{counts.impl}</Field>
            <Field label="下游发现">{counts.finding || '无'}</Field>
            <Field label="下游 Gate">{counts.gate || '无'}</Field>
          </div>
          {contracts.length > 0 && (
            <div className="detail-block">
              <span className="detail-label">读取该表的契约</span>
              <div className="node-chips">
                {contracts.map((node) => (
                  <button
                    type="button"
                    key={node.key}
                    className="node-chip"
                    onClick={() => selectCase(node.key.replace('contract:', ''))}
                  >
                    {node.key.replace('contract:', '')}
                  </button>
                ))}
              </div>
            </div>
          )}
          {nodeImpact?.truncated && <p className="muted">下游超过深度上限，已截断。</p>}
        </Card>
      );
    }

    if (selectedType === 'run') {
      const meta = selectedNode.metadata;
      const runId = meta.runId ?? selectedNode.name.split(':')[0];
      const resultId = meta.resultId ?? selectedNode.name.split(':')[1];
      const status = meta.status ?? '';
      const [caseId, engine] = String(selectedNode.label ?? '')
        .replace(/^#\d+\s*/, '')
        .split(' ')[0]
        .split(':');
      return (
        <Card
          title={`运行 #${runId} · 结果 #${resultId}`}
          sub={selectedNode.label}
          actions={<StatusBadge status={status} dot={false} label={statusText(status)} />}
        >
          <div className="meta-grid">
            <Field label="运行">{`#${runId}`}</Field>
            <Field label="结果 ID">{resultId}</Field>
            <Field label="契约">{caseId || '—'}</Field>
            <Field label="引擎">
              {engines.find((item) => item.id === engine)?.name ?? engine ?? '—'}
            </Field>
          </div>
          <div className="detail-block">
            <span className="detail-label">说明</span>
            <p>
              执行节点表示运行 #{runId} 中结果 #{resultId} 的这一次实现；用结果 ID
              隔离同批其他用例，后续差异与发现都挂在它下面。
            </p>
          </div>
          <div className="side-actions">
            <button type="button" className="btn primary" onClick={() => onOpenRun(runId)}>
              <Icon name="play" size={15} />
              打开运行
            </button>
          </div>
        </Card>
      );
    }

    if (selectedType === 'diff') {
      const meta = selectedNode.metadata;
      const resultId = meta.resultId ?? selectedNode.name;
      const runId = meta.runId;
      const status = meta.status ?? '';
      const [caseId, engine] = String(selectedNode.label ?? '').split(' ')[0].split(':');
      const related = nodeImpact?.nodes?.filter((item) => item.kind === 'finding') ?? [];
      return (
        <Card
          title={`差异 #${resultId}`}
          sub={selectedNode.label}
          actions={<StatusBadge status={status} dot={false} />}
        >
          <div className="detail-block">
            <span className="detail-label">说明</span>
            <p>
              FAIL 或 ERROR 的执行会生成差异节点，status 区分比较失败和执行异常；RAISES
              指向 result_id 匹配的发现。
            </p>
          </div>
          <div className="meta-grid">
            <Field label="结果 ID">{resultId}</Field>
            <Field label="运行">{runId != null ? `#${runId}` : '—'}</Field>
            <Field label="契约">{caseId || '—'}</Field>
            <Field label="引擎">
              {engines.find((item) => item.id === engine)?.name ?? engine ?? '—'}
            </Field>
          </div>
          {related.length > 0 && (
            <div className="lineage-issues">
              <span className="detail-label">由此差异触发的发现</span>
              {renderFindings(related)}
            </div>
          )}
          <div className="side-actions">
            {runId != null && (
              <button type="button" className="btn" onClick={() => onOpenRun(runId)}>
                <Icon name="play" size={15} />
                打开运行
              </button>
            )}
            <button type="button" className="btn primary" onClick={() => onNavigate('diff')}>
              <Icon name="columns" size={15} />
              打开差异
            </button>
          </div>
        </Card>
      );
    }

    if (selectedType === 'finding') {
      const issue = issueFor(selectedNode.name);
      const meta = selectedNode.metadata;
      const manual = meta.source === 'manual';
      const status = issue?.status ?? meta.status ?? 'OPEN';
      const blockedGates = (nodeImpact?.edges ?? [])
        .filter((edge) => edge.kind === 'BLOCKS')
        .map((edge) => edge.to);
      return (
        <Card
          title={issue?.title ?? selectedNode.label}
          sub={[
            issue?.id ?? `#${selectedNode.name}`,
            issue?.caseId,
            issue?.engine
          ]
            .filter(Boolean)
            .join(' · ')}
          actions={<StatusBadge status={status} dot={false} />}
        >
          {issue && (
            <>
              <div className="detail-block">
                <span className="detail-label">影响</span>
                <p>{issue.impact}</p>
              </div>
              <div className="meta-grid">
                <Field label="严重级别">
                  <StatusBadge status={issue.severity} dot={false} />
                </Field>
                <Field label="负责人">{issue.owner}</Field>
                <Field label="首次运行">{issue.firstSeenRun}</Field>
                <Field label="最近运行">{issue.lastSeenRun}</Field>
              </div>
            </>
          )}
          <div className="detail-block">
            <span className="detail-label">证据来源</span>
            <p>
              {manual
                ? '人工登记的问题，没有 result_id；通过 run_id 归到套件并挂接在契约或实现上，不推断差异或阻断关系。'
                : `按 result_id = ${meta.resultId ?? '—'} 关联到运行 #${meta.runId ?? '—'} 的失败结果。`}
            </p>
          </div>
          {blockedGates.length > 0 && (
            <div className="detail-block">
              <span className="detail-label">阻断的 Gate（BLOCKS）</span>
              <div className="node-chips">
                {blockedGates.map((key) => (
                  <button
                    type="button"
                    key={key}
                    className="node-chip"
                    onClick={() => setSelectedKey(key)}
                  >
                    {gateLabel(key)}
                  </button>
                ))}
              </div>
            </div>
          )}
          <div className="side-actions">
            <button type="button" className="btn primary" onClick={() => onNavigate('findings')}>
              <Icon name="alert" size={15} />
              打开发现
            </button>
          </div>
        </Card>
      );
    }

    if (selectedType === 'gate') {
      const meta = selectedNode.metadata;
      const decision = meta.decision ?? 'PENDING';
      const runId = meta.runId;
      const blockerKeys = (graphData?.edges ?? [])
        .filter((edge) => edge.to === selectedKey && edge.kind === 'BLOCKS')
        .map((edge) => edge.from);
      const explanation =
        decision === 'PASS'
          ? '全部证据通过。'
          : decision === 'WARN'
            ? '验收通过，但存在已接受的豁免项；豁免记录在问题台账里。'
            : decision === 'BLOCK'
              ? '运行 Gate 阻断：存在未豁免的失败证据或未执行的实现。BLOCK 是运行级结论，可能来自覆盖不完整或其他契约；下方只列出实际以 BLOCKS 边指向本 Gate 的节点。'
              : '尚未评估 Gate。';
      return (
        <Card
          title={`Gate #${runId} ${decision}`}
          sub={`运行级结论 · ${selectedNode.label}`}
          actions={<StatusBadge status={decision} dot={false} />}
        >
          <div className="detail-block">
            <span className="detail-label">判定口径</span>
            <p>{explanation}</p>
          </div>
          <div className="meta-grid">
            <Field label="判定">{decision}</Field>
            <Field label="运行">{`#${runId}`}</Field>
            <Field label="BLOCKS 边">{blockerKeys.length || '无'}</Field>
            <Field label="节点">{selectedNode.label}</Field>
          </div>
          {blockerKeys.length > 0 && (
            <div className="detail-block">
              <span className="detail-label">阻断来源（BLOCKS）</span>
              <div className="node-chips">
                {blockerKeys.map((key) => (
                  <button
                    type="button"
                    key={key}
                    className="node-chip"
                    onClick={() => setSelectedKey(key)}
                  >
                    {key.startsWith('finding:')
                      ? `发现 #${key.split(':')[1]}`
                      : key.startsWith('diff:')
                        ? `差异 #${key.split(':')[1]}`
                        : key}
                  </button>
                ))}
              </div>
            </div>
          )}
          <div className="side-actions">
            <button type="button" className="btn primary" onClick={() => onOpenRun(runId)}>
              <Icon name="play" size={15} />
              打开运行
            </button>
          </div>
        </Card>
      );
    }

    // 默认：契约节点（图的根）。
    return (
      <Card
        title={`${contract.id} · ${contract.title}`}
        sub={`契约 ${dataset.contractVersion} · ${coveredEngines.length} 个实现`}
        actions={<StatusBadge status={overall} dot={false} label={statusText(overall)} />}
      >
        <p className="detail-text">
          覆盖 {coveredEngines.length} 个引擎实现，读取{' '}
          {contract.tables.length ? contract.tables.join('、') : '契约未声明'}；当前证据链关联{' '}
          {graphFindings.length} 个发现。
        </p>

        <div className="meta-grid">
          <Field label="引擎实现">{coveredEngines.length}</Field>
          <Field label="关联发现">{graphFindings.length}</Field>
          <Field label="最近结果">{statusText(overall) ?? overall}</Field>
          <Field label="最近运行">{latestRun ? latestRun.id.slice(-4) : '—'}</Field>
        </div>

        <div className="lineage-links">
          <div>
            <span className="detail-label">
              <Icon name="server" size={14} /> 查询实现
            </span>
            <div className="node-chips">
              {implNodes.length > 0 ? (
                implNodes.map((impl) => (
                  <button
                    type="button"
                    key={impl.key}
                    className="node-chip"
                    onClick={() => setSelectedKey(impl.key)}
                  >
                    {impl.title}
                  </button>
                ))
              ) : (
                <span className="muted">暂无实现节点</span>
              )}
            </div>
          </div>
          <div>
            <span className="detail-label">
              <Icon name="database" size={14} /> 读取表（背景）
            </span>
            <div className="node-chips">
              {contract.tables.map((table) => (
                <button
                  type="button"
                  className="node-chip"
                  key={table}
                  onClick={() => setSelectedKey(`table:${table}`)}
                >
                  {table}
                </button>
              ))}
            </div>
          </div>
        </div>

        <div className="lineage-issues">
          <span className="detail-label">自动登记的发现（按 result_id 关联）</span>
          {renderFindings(autoFindings, '当前证据链没有自动登记的发现。')}
        </div>
        <div className="lineage-issues">
          <span className="detail-label">人工登记的发现（无 result_id）</span>
          {renderFindings(manualFindings, '当前契约没有人工登记的发现。')}
        </div>

        <div className="callout">
          <Icon name="alert" size={16} />
          <span>
            修改 <strong>{contract.id}</strong> 需要重跑 {coveredEngines.length} 个实现
            {graphFindings.length > 0
              ? `，并复核 ${graphFindings.length} 个关联发现`
              : '，当前没有关联发现'}
            。
          </span>
        </div>

        <div className="side-actions">
          {latestRun && (
            <button type="button" className="btn" onClick={() => onOpenRun(latestRun.id)}>
              <Icon name="play" size={15} />
              打开运行
            </button>
          )}
          <button type="button" className="btn primary" onClick={() => onNavigate('evidence')}>
            <Icon name="shield" size={15} />
            查看证据
          </button>
        </div>
      </Card>
    );
  };

  return (
    <div className="page">
      <PageHead
        eyebrow="治理"
        title="覆盖与影响"
        sub="契约 → 三引擎实现 → 运行 → 差异 → 发现 → Gate 的证据链；数据来自 /api/lineage 的覆盖矩阵与影响分析，表作为背景输入回答变更影响。"
        actions={
          <>
            <button
              type="button"
              className="btn"
              onClick={handleCopyMermaid}
              disabled={copying}
            >
              <Icon name="branch" size={16} />
              {copying ? '复制中…' : '导出 Mermaid'}
            </button>
            <button type="button" className="btn primary" onClick={() => onNavigate('evidence')}>
              <Icon name="shield" size={16} />
              查看证据
            </button>
          </>
        }
      />

      <div className="stat-strip stat-strip-4">
        <div className="stat-tile">
          <span>契约</span>
          <strong>{contractIds.length}</strong>
          <small>查询契约条款</small>
        </div>
        <div className="stat-tile">
          <span>查询实现</span>
          <strong>{coveredCount}</strong>
          <small>已声明实现 · 跨 {matrixEngines.length} 个引擎</small>
        </div>
        <div className="stat-tile">
          <span>已执行</span>
          <strong>
            {executedCount}/{coveredCount}
          </strong>
          <small>已有结果的实现 / 已声明实现</small>
        </div>
        <div className="stat-tile">
          <span>未关闭发现</span>
          <strong className="tone-red-text">{openFindings.length}</strong>
          <small>问题台账中待处理或处理中</small>
        </div>
      </div>

      <div className="lineage-layout">
        <Card
          title="证据链"
          sub="点击节点查看覆盖、结果与影响"
          actions={
            <div className="legend">
              {LAYERS.map((layer) => (
                <span key={layer.label}>
                  <i className="legend-dot" style={{ background: layer.color }} />
                  {layer.label}
                </span>
              ))}
            </div>
          }
          bodyClass="lineage-body"
        >
          {!initialRuns.length && (
            <div className="callout" style={{ margin: '4px 4px 8px' }}>
              <Icon name="alert" size={16} />
              <span>
                尚无运行结果：覆盖矩阵区分“未声明”（没有实现）与“未执行”（有实现但还没有结果）；创建运行后证据链会自动补齐。
              </span>
            </div>
          )}

          <div className="lineage-canvas">
            {graphLoading && !graphData ? (
              <p className="muted">正在加载证据链…</p>
            ) : layout.nodes.length <= 1 ? (
              <p className="muted">当前契约尚无证据节点。</p>
            ) : (
              <svg
                viewBox={`0 0 ${layout.width} ${layout.height}`}
                role="img"
                aria-label="契约到实现的测试证据链"
                style={{ maxWidth: layout.width }}
              >
                <defs>
                  <marker
                    id="coverage-arrow"
                    viewBox="0 0 10 10"
                    refX="8"
                    refY="5"
                    markerWidth="5"
                    markerHeight="5"
                    orient="auto-start-reverse"
                  >
                    <path d="M 0 0 L 10 5 L 0 10 z" className="lineage-arrow" />
                  </marker>
                </defs>

                {edges.map((edge, index) => {
                  const active =
                    edge.from.key === selectedKey || edge.to.key === selectedKey;
                  const blocks = edge.kind === 'BLOCKS';
                  return (
                    <path
                      key={`${edge.from.key}-${edge.to.key}-${edge.kind}-${index}`}
                      d={edgePath(edge.from, edge.to)}
                      className={`lineage-edge ${blocks ? 'blocks' : ''} ${
                        active ? 'active' : ''
                      }`}
                      style={
                        blocks
                          ? {
                              stroke: active ? '#dc2626' : '#fca5a5',
                              strokeDasharray: '5 3'
                            }
                          : undefined
                      }
                      markerEnd="url(#coverage-arrow)"
                    >
                      <title>{`${edge.kind} · ${edge.from.key} → ${edge.to.key}`}</title>
                    </path>
                  );
                })}

                {layout.nodes.map((node) => {
                  const isSelected = node.key === selectedKey;
                  const alert =
                    node.kind === 'finding' ||
                    (node.kind === 'gate' && node.metadata.decision === 'BLOCK');
                  return (
                    <g
                      key={node.key}
                      transform={`translate(${node.x}, ${node.y})`}
                      className={`lineage-node ${isSelected ? 'selected' : ''}`}
                      onClick={() => setSelectedKey(node.key)}
                      role="button"
                      tabIndex={0}
                      onKeyDown={(event) => {
                        if (event.key === 'Enter' || event.key === ' ') setSelectedKey(node.key);
                      }}
                    >
                      <rect width={node.w} height={node.h} rx="10" className="lineage-node-bg" />
                      <rect
                        width="4"
                        height={node.h - 16}
                        x="0"
                        y="8"
                        rx="2"
                        fill={node.accent}
                      />
                      <text x="14" y="23" className="lineage-node-title">
                        {node.title}
                      </text>
                      <text x="14" y="40" className="lineage-node-sub">
                        {node.sub}
                      </text>
                      {alert && (
                        <circle cx={node.w - 13} cy="13" r="4" className="lineage-node-alert" />
                      )}
                      <title>{node.key}</title>
                    </g>
                  );
                })}
              </svg>
            )}
          </div>

          <div className="lineage-tables">
            <span className="lineage-tables-label">
              <Icon name="database" size={13} /> 背景输入
            </span>
            {contract.tables.map((table) => (
              <button
                type="button"
                className="node-chip"
                key={table}
                onClick={() => setSelectedKey(`table:${table}`)}
              >
                {table}
              </button>
            ))}
            <span className="muted">
              上游表不进入下游影响链 · 点击表可查看改动会影响谁
            </span>
          </div>

          <div className="lineage-foot">
            <span>
              <i className="legend-line" /> COVERS → EXECUTES → PRODUCES → RAISES → BLOCKS
            </span>
            <span className="muted">
              当前契约 {contract.id} · {coveredEngines.length} 个实现 · 下游节点{' '}
              {Math.max(0, layout.nodes.length - 1)}
              {graphData?.truncated ? ' · 已截断' : ''}
            </span>
          </div>
        </Card>

        <aside className="lineage-side">{renderSide()}</aside>
      </div>

      <Card
        title="契约覆盖矩阵"
        sub="契约 × 引擎：未声明 = 没有实现；未执行 = 有实现但尚无结果；已跳过 = 本次结果被跳过；点击行切换证据链"
        bodyClass="flush"
      >
        <div className="table-wrap coverage-table-wrap">
          <table className="table table-compact coverage-table">
            <thead>
              <tr>
                <th>契约</th>
                <th>实现</th>
                {matrixEngines.map((engine) => (
                  <th key={engine}>
                    {engines.find((item) => item.id === engine)?.name ?? engine}
                  </th>
                ))}
                <th>最近结果</th>
                <th>未关闭发现</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {contractIds.map((caseId) => {
                const item =
                  caseCatalog.find((entry) => entry.id === caseId) ?? { id: caseId, title: caseId };
                const rowCells = cells[caseId];
                const implCount = matrixEngines.filter(
                  (engine) => rowCells?.[engine]?.covered
                ).length;
                const caseFindings = openByCase.get(caseId) ?? 0;
                return (
                  <tr
                    key={caseId}
                    className={`clickable ${caseId === selectedCaseId ? 'row-selected' : ''}`}
                    onClick={() => selectCase(caseId)}
                  >
                    <td>
                      <div className="cell-main">
                        <span className="mono">{caseId}</span>
                        <strong>{item.title}</strong>
                      </div>
                    </td>
                    <td className="mono muted">{implCount}</td>
                    {matrixEngines.map((engine) => (
                      <td key={engine}>
                        <CoverageBadge cell={rowCells?.[engine]} />
                      </td>
                    ))}
                    <td>
                      <StatusBadge
                        status={overallStatus(rowCells)}
                        dot={false}
                        label={statusText(overallStatus(rowCells))}
                      />
                    </td>
                    <td>
                      {caseFindings > 0 ? (
                        <span className="finding-count">{caseFindings}</span>
                      ) : (
                        <span className="muted">—</span>
                      )}
                    </td>
                    <td className="chevron-cell">
                      <Icon name="chevronRight" size={16} />
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      </Card>
    </div>
  );
}
