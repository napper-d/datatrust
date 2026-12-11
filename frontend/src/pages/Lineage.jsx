import { useMemo, useState } from 'react';
import Icon from '../components/Icon.jsx';
import { Badge, Card, Empty, Field, PageHead, StatusBadge } from '../components/ui.jsx';
import { triggerLabel } from '../data/uiConfig.js';

const NODE_W = 150;
const NODE_H = 56;
const BUS_X = 566;

const LAYERS = [
  { label: '契约', color: '#4f46e5' },
  { label: '查询实现', color: '#2563eb' },
  { label: '运行', color: '#475569' },
  { label: '差异', color: '#d97706' },
  { label: '发现', color: '#dc2626' },
  { label: 'Gate', color: '#059669' }
];

function implY(index, total) {
  if (total === 1) return 168;
  if (total === 2) return 108 + index * 120;
  return 40 + index * 108;
}

function overallResult(caseId, caseCatalog, runCaseResults) {
  const entry = caseCatalog.find((item) => item.id === caseId);
  const row = runCaseResults.find((item) => item.id === caseId);
  if (!entry) return 'SKIPPED';
  const statuses = entry.engines.map((engine) => row?.[engine]);
  if (statuses.some((status) => status === 'ERROR')) return 'ERROR';
  if (statuses.some((status) => status === 'FAIL')) return 'FAIL';
  if (statuses.some((status) => status === 'WARN')) return 'WARN';
  if (statuses.every((status) => status === 'PASS')) return 'PASS';
  return 'SKIPPED';
}

function truncate(text, length) {
  return text.length > length ? `${text.slice(0, length)}…` : text;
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

function busPaths(source, targets) {
  const centers = targets.map((target) => target.y + target.h / 2);
  const branches = targets.map(
    (target) => `M ${BUS_X} ${target.y + target.h / 2} L ${target.x} ${target.y + target.h / 2}`
  );

  if (source.x + source.w <= BUS_X) {
    const startX = source.x + source.w;
    const startY = source.y + source.h / 2;
    const endY = centers.reduce(
      (best, value) => (Math.abs(value - startY) > Math.abs(best - startY) ? value : best),
      centers[0]
    );
    return [`M ${startX} ${startY} L ${BUS_X} ${startY} L ${BUS_X} ${endY}`, ...branches];
  }

  const startX = source.x + source.w / 2;
  const startY = source.y + source.h;
  const trunkY = startY + 14;
  const bottom = Math.max(...centers);
  return [
    `M ${startX} ${startY} L ${startX} ${trunkY} L ${BUS_X} ${trunkY} L ${BUS_X} ${bottom}`,
    ...branches
  ];
}

export default function Lineage(props) {
  if (!props.caseCatalog.length || !props.initialRuns.length) {
    return (
      <div className="page">
        <PageHead eyebrow="治理 · 覆盖与影响" title="覆盖" sub="先导入套件并创建运行。" />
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
  gate,
  initialRuns,
  issues,
  lineageDetails,
  runCaseResults,
  notify,
  onNavigate,
  onOpenRun
}) {
  const [selectedCaseId, setSelectedCaseId] = useState('B05');
  const [selectedNodeId, setSelectedNodeId] = useState('contract:B05');

  const contract = caseCatalog.find((item) => item.id === selectedCaseId) ?? caseCatalog[0];
  const result = runCaseResults.find((item) => item.id === selectedCaseId);
  const detail = lineageDetails[selectedCaseId] ?? { diff: null, findings: [] };
  const latestRun = initialRuns[0];
  const findings = detail.findings
    .map((id) => issues.find((item) => item.id === id))
    .filter(Boolean);
  const overall = overallResult(selectedCaseId, caseCatalog, runCaseResults);
  // Gate 是运行级结论，不能按单条契约猜；没有 Gate 时显示未评估。
  const caseGate = gate?.status ?? 'PENDING';

  const impls = useMemo(
    () =>
      contract.engines.map((engine, index) => {
        const engineMeta = engines.find((item) => item.id === engine);
        const status = result?.[engine] ?? 'SKIPPED';
        const file = `${contract.id}.${engine === 'neo4j' ? 'cypher' : 'sql'}`;
        return {
          id: `impl:${engine}`,
          type: 'impl',
          engine,
          engineName: engineMeta?.name ?? engine,
          color: engineMeta?.color ?? '#64748b',
          status,
          path: `packs/movie-dw/queries/${engine}/${file}`,
          x: 220,
          y: implY(index, contract.engines.length),
          w: NODE_W,
          h: NODE_H,
          title: engineMeta?.name ?? engine,
          sub: `${file} · ${status}`
        };
      }),
    [contract, result]
  );

  const nodes = useMemo(() => {
    const contractNode = {
      id: `contract:${contract.id}`,
      type: 'contract',
      x: 16,
      y: 168,
      w: NODE_W,
      h: 64,
      accent: '#4f46e5',
      title: `${contract.id} 契约`,
      sub: contract.title
    };
    const runNode = {
      id: 'run',
      type: 'run',
      x: 400,
      y: 168,
      w: NODE_W,
      h: 64,
      accent: '#475569',
      title: latestRun.id,
      sub: `${triggerLabel(latestRun.trigger)} · ${latestRun.gate}`
    };
    const diffNode = detail.diff
      ? {
          id: 'diff',
          type: 'diff',
          x: 580,
          y: 40,
          w: 170,
          h: 64,
          accent: '#d97706',
          title: `差异 ${detail.diff.id}`,
          sub: detail.diff.summary
        }
      : {
          id: 'result',
          type: 'result',
          x: 580,
          y: 40,
          w: 170,
          h: 64,
          accent: overall === 'PASS' ? '#059669' : '#d97706',
          title: `结果 ${overall}`,
          sub: `${contract.engines.length} 个实现 · ${latestRun.id.slice(-4)}`
        };
    const findingNodes = findings.map((issue, index) => ({
      id: `finding:${issue.id}`,
      type: 'finding',
      x: 580,
      y: 130 + index * 76,
      w: 170,
      h: NODE_H,
      accent: '#dc2626',
      title: issue.id,
      sub: truncate(issue.title, 16),
      issue
    }));
    const gateNode = {
      id: 'gate',
      type: 'gate',
      x: 770,
      y: 168,
      w: NODE_W,
      h: 64,
      accent: caseGate === 'PASS' ? '#059669' : caseGate === 'WARN' ? '#d97706' : caseGate === 'BLOCK' ? '#dc2626' : '#475569',
      title: `Gate ${caseGate}`,
      sub:
        caseGate === 'PASS'
          ? '全部证据通过'
          : caseGate === 'WARN'
            ? '通过，存在已接受豁免'
            : caseGate === 'BLOCK'
              ? `${findings.length} 个发现待关闭`
              : '尚未评估'
    };
    return [contractNode, ...impls, runNode, diffNode, ...findingNodes, gateNode];
  }, [caseGate, contract, detail.diff, findings, impls, latestRun, overall]);

  const nodeMap = useMemo(() => Object.fromEntries(nodes.map((node) => [node.id, node])), [nodes]);
  const selectedNode = nodeMap[selectedNodeId] ?? nodes[0];
  const selectedType = selectedNode.type;

  const edges = useMemo(() => {
    const contractNode = nodes.find((node) => node.type === 'contract');
    const runNode = nodes.find((node) => node.type === 'run');
    const diffNode = nodes.find((node) => node.type === 'diff');
    const resultNode = nodes.find((node) => node.type === 'result');
    const gateNode = nodes.find((node) => node.type === 'gate');
    const findingNodes = nodes.filter((node) => node.type === 'finding');
    const list = [];

    impls.forEach((impl) => {
      list.push({ from: contractNode, to: impl });
      list.push({ from: impl, to: runNode });
    });
    if (diffNode) {
      list.push({ from: runNode, to: diffNode });
      list.push({ from: diffNode, to: findingNodes, bus: true });
    } else {
      list.push({ from: runNode, to: resultNode });
      if (findingNodes.length > 0) {
        list.push({ from: runNode, to: findingNodes, bus: true });
      }
    }
    findingNodes.forEach((node) => list.push({ from: node, to: gateNode }));
    if (findingNodes.length === 0) {
      list.push({ from: runNode, to: gateNode, dashed: true });
    }
    return list;
  }, [impls, nodes]);

  const openFindings = issues.filter((item) => ['OPEN', 'FIXING'].includes(item.status));
  const implementations = caseCatalog.reduce((total, item) => total + item.engines.length, 0);

  const selectCase = (caseId) => {
    setSelectedCaseId(caseId);
    setSelectedNodeId(`contract:${caseId}`);
  };

  const renderSide = () => {
    if (selectedType === 'impl') {
      const related = findings.find((issue) => issue.engine === selectedNode.engine);
      return (
        <Card
          title={selectedNode.engineName}
          sub={`${contract.id} · ${selectedNode.status}`}
          actions={<StatusBadge status={selectedNode.status} dot={false} />}
        >
          <div className="detail-block">
            <span className="detail-label">实现路径</span>
            <p className="mono detail-mono">{selectedNode.path}</p>
          </div>
          <div className="meta-grid">
            <Field label="契约">{contract.id}</Field>
            <Field label="引擎模式">
              {engines.find((item) => item.id === selectedNode.engine)?.mode === 'FIXTURE'
                ? 'fixture 回放'
                : '实时连接'}
            </Field>
            <Field label="读取表">
              {contract.tables.length ? contract.tables.join('、') : '契约未声明'}
            </Field>
            <Field label="关联发现">{related ? related.id : '无'}</Field>
          </div>
          {related && (
            <div className="lineage-issues">
              <span className="detail-label">关联发现</span>
              <button type="button" className="lineage-issue" onClick={() => onNavigate('findings')}>
                <span className="mono">{related.id}</span>
                <span>{related.title}</span>
                <Icon name="chevronRight" size={14} />
              </button>
            </div>
          )}
          <div className="side-actions">
            <button type="button" className="btn" onClick={() => onOpenRun(latestRun.id)}>
              <Icon name="play" size={15} />
              打开运行
            </button>
            {detail.diff && (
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
      const related = findings.filter((issue) => contract.tables.includes(selectedNode.table));
      return (
        <Card
          title={selectedNode.table}
          sub={`背景表 · 被 ${contract.id} 的 ${contract.engines.length} 个实现读取`}
          actions={<Badge tone="gray">背景</Badge>}
        >
          <div className="detail-block">
            <span className="detail-label">说明</span>
            <p>
              该表是契约声明的输入，不在本平台做数据质量监控；此处用于回答“这条契约读取了哪些表、
              改动会影响谁”。
            </p>
          </div>
          <div className="meta-grid">
            <Field label="读取实现">{contract.engines.length}</Field>
            <Field label="关联契约">{contract.id}</Field>
            <Field label="关联发现">{related.length || '无'}</Field>
            <Field label="最近运行">{latestRun.id.slice(-4)}</Field>
          </div>
          <div className="lineage-links">
            <div>
              <span className="detail-label">
                <Icon name="server" size={14} /> 读取该表的实现
              </span>
              <div className="node-chips">
                {impls.map((impl) => (
                  <button
                    type="button"
                    key={impl.id}
                    className="node-chip"
                    onClick={() => setSelectedNodeId(impl.id)}
                  >
                    {impl.engineName}
                  </button>
                ))}
              </div>
            </div>
          </div>
          <div className="side-actions">
            <button type="button" className="btn primary" onClick={() => onNavigate('evidence')}>
              <Icon name="shield" size={15} />
              查看证据
            </button>
          </div>
        </Card>
      );
    }

    if (selectedType === 'run') {
      return (
        <Card
          title={latestRun.id}
          sub={`${triggerLabel(latestRun.trigger)} · ${latestRun.contractVersion}`}
          actions={<StatusBadge status={latestRun.gate} dot={false} />}
        >
          <div className="meta-grid">
            <Field label="被测构建">{latestRun.sutBuild}</Field>
            <Field label="契约版本">{latestRun.contractVersion}</Field>
            <Field label="用例">
              {latestRun.passed}/{latestRun.cases}
            </Field>
            <Field label="耗时">{latestRun.duration}</Field>
          </div>
          <div className="detail-block">
            <span className="detail-label">说明</span>
            <p>
              本次运行执行了 17 条契约用例，并把差异与证据写入运行记录；Gate 由证据严重级别汇总得出。
            </p>
          </div>
          <div className="side-actions">
            <button type="button" className="btn primary" onClick={() => onOpenRun(latestRun.id)}>
              <Icon name="play" size={15} />
              打开运行
            </button>
          </div>
        </Card>
      );
    }

    if (selectedType === 'diff') {
      return (
        <Card
          title={`差异 ${detail.diff.id}`}
          sub={detail.diff.summary}
          actions={<StatusBadge status={detail.diff.status} dot={false} />}
        >
          <div className="detail-block">
            <span className="detail-label">说明</span>
            <p>该差异由运行 {latestRun.id} 的逐行比较产生，已自动登记为关联发现。</p>
          </div>
          <div className="side-actions">
            <button type="button" className="btn primary" onClick={() => onNavigate('diff')}>
              <Icon name="columns" size={15} />
              打开差异
            </button>
          </div>
        </Card>
      );
    }

    if (selectedType === 'finding') {
      const issue = selectedNode.issue;
      return (
        <Card
          title={issue.title}
          sub={`${issue.id} · ${issue.caseId} · ${issue.engine}`}
          actions={<StatusBadge status={issue.status} dot={false} />}
        >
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
      return (
        <Card
          title={`Gate ${caseGate}`}
          sub={`${contract.id} · 本契约结果 ${overall}`}
          actions={<StatusBadge status={caseGate} dot={false} />}
        >
          <div className="detail-block">
            <span className="detail-label">判定口径</span>
            <p>
              {caseGate === 'PASS'
                ? '该契约的全部实现通过，未产生差异或发现。'
                : caseGate === 'WARN'
                  ? '验收通过，但存在已接受的豁免项；豁免记录在问题台账里。'
                  : caseGate === 'BLOCK'
                    ? '运行 Gate 阻断：存在失败证据或未执行的实现，需修复后重新验收。'
                    : '本轮尚未评估 Gate；运行结束后由 GateEvaluator 自动判定。'}
            </p>
          </div>
          <div className="meta-grid">
            <Field label="本契约结果">{overall}</Field>
            <Field label="关联发现">{findings.length}</Field>
            <Field label="差异">{detail.diff ? detail.diff.id : '无'}</Field>
            <Field label="整体 Gate">{gate.status}</Field>
          </div>
          <div className="side-actions">
            <button type="button" className="btn primary" onClick={() => onNavigate('evidence')}>
              <Icon name="shield" size={15} />
              查看证据
            </button>
          </div>
        </Card>
      );
    }

    if (selectedType === 'result') {
      return (
        <Card
          title={`结果 ${overall}`}
          sub={`${contract.id} · ${contract.engines.length} 个实现`}
          actions={<StatusBadge status={overall} dot={false} />}
        >
          <div className="detail-block">
            <span className="detail-label">说明</span>
            <p>本契约没有行级差异，运行结果直接进入 Gate 评估。</p>
          </div>
          <div className="side-actions">
            <button type="button" className="btn primary" onClick={() => onOpenRun(latestRun.id)}>
              <Icon name="play" size={15} />
              打开运行
            </button>
          </div>
        </Card>
      );
    }

    return (
      <Card
        title={`${contract.id} · ${contract.title}`}
        sub={`契约 ${dataset.contractVersion} · ${contract.engines.length} 个实现`}
        actions={<StatusBadge status={overall} dot={false} />}
      >
        <p className="detail-text">
          覆盖 {contract.engines.length} 个引擎实现，读取{' '}
          {contract.tables.length ? contract.tables.join('、') : '契约未声明'}；当前关联{' '}
          {findings.length} 个发现。
        </p>

        <div className="meta-grid">
          <Field label="引擎实现">{contract.engines.length}</Field>
          <Field label="关联发现">{findings.length}</Field>
          <Field label="最近结果">{overall}</Field>
          <Field label="最近运行">{latestRun.id.slice(-4)}</Field>
        </div>

        <div className="lineage-links">
          <div>
            <span className="detail-label">
              <Icon name="server" size={14} /> 查询实现
            </span>
            <div className="node-chips">
              {impls.map((impl) => (
                <button
                  type="button"
                  key={impl.id}
                  className="node-chip"
                  onClick={() => setSelectedNodeId(impl.id)}
                >
                  {impl.engineName}
                </button>
              ))}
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
                  onClick={() => setSelectedNodeId(`table:${table}`)}
                >
                  {table}
                </button>
              ))}
            </div>
          </div>
        </div>

        <div className="callout">
          <Icon name="alert" size={16} />
          <span>
            修改 <strong>{contract.id}</strong> 需要重跑 {contract.engines.length} 个实现
            {findings.length > 0 ? `，并复核 ${findings.length} 个关联发现` : '，当前没有关联发现'}。
          </span>
        </div>

        <div className="side-actions">
          <button type="button" className="btn" onClick={() => onOpenRun(latestRun.id)}>
            <Icon name="play" size={15} />
            打开运行
          </button>
          {detail.diff ? (
            <button type="button" className="btn primary" onClick={() => onNavigate('diff')}>
              <Icon name="columns" size={15} />
              查看差异
            </button>
          ) : (
            <button type="button" className="btn primary" onClick={() => onNavigate('evidence')}>
              <Icon name="shield" size={15} />
              查看证据
            </button>
          )}
        </div>
      </Card>
    );
  };

  return (
    <div className="page">
      <PageHead
        eyebrow="治理"
        title="覆盖与影响"
        sub="契约 → 三引擎实现 → 运行 → 差异 → 发现 → Gate 的证据链；表作为背景输入，回答覆盖缺口与变更影响。"
        actions={
          <>
            <button
              type="button"
              className="btn"
              onClick={() => notify('Mermaid 定义已复制（演示）', 'info')}
            >
              <Icon name="branch" size={16} />
              导出 Mermaid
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
          <strong>{caseCatalog.length}</strong>
          <small>查询契约条款</small>
        </div>
        <div className="stat-tile">
          <span>查询实现</span>
          <strong>{implementations}</strong>
          <small>跨 3 个引擎</small>
        </div>
        <div className="stat-tile">
          <span>覆盖</span>
          <strong>
            {caseCatalog.length}/{caseCatalog.length}
          </strong>
          <small>每条契约至少 1 个实现</small>
        </div>
        <div className="stat-tile">
          <span>未关闭发现</span>
          <strong className="tone-red-text">{openFindings.length}</strong>
          <small>绑定契约与运行</small>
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
          <div className="lineage-canvas">
            <svg viewBox="0 0 930 340" role="img" aria-label="契约到实现的测试证据链">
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
                if (edge.bus) {
                  const active =
                    edge.from.id === selectedNodeId ||
                    edge.to.some((target) => target.id === selectedNodeId);
                  return (
                    <g key={`${edge.from.id}-bus-${index}`}>
                      {busPaths(edge.from, edge.to).map((d, pathIndex) => (
                        <path
                          key={pathIndex}
                          d={d}
                          className={`lineage-edge ${active ? 'active' : ''}`}
                          markerEnd="url(#coverage-arrow)"
                        />
                      ))}
                    </g>
                  );
                }
                return (
                  <path
                    key={`${edge.from.id}-${edge.to.id}-${index}`}
                    d={edgePath(edge.from, edge.to)}
                    className={`lineage-edge ${edge.dashed ? 'dashed' : ''} ${
                      edge.from.id === selectedNodeId || edge.to.id === selectedNodeId ? 'active' : ''
                    }`}
                    markerEnd="url(#coverage-arrow)"
                  />
                );
              })}

              {nodes.map((node) => {
                const isSelected = node.id === selectedNodeId;
                return (
                  <g
                    key={node.id}
                    transform={`translate(${node.x}, ${node.y})`}
                    className={`lineage-node ${isSelected ? 'selected' : ''}`}
                    onClick={() => setSelectedNodeId(node.id)}
                    role="button"
                    tabIndex={0}
                    onKeyDown={(event) => {
                      if (event.key === 'Enter' || event.key === ' ') setSelectedNodeId(node.id);
                    }}
                  >
                    <rect width={node.w} height={node.h} rx="10" className="lineage-node-bg" />
                    <rect width="4" height={node.h - 16} x="0" y="8" rx="2" fill={node.accent} />
                    <text x="14" y="24" className="lineage-node-title">
                      {node.title}
                    </text>
                    <text x="14" y={node.h > 60 ? 42 : 39} className="lineage-node-sub">
                      {node.sub}
                    </text>
                    {node.type === 'finding' && (
                      <circle cx={node.w - 13} cy="13" r="4" className="lineage-node-alert" />
                    )}
                  </g>
                );
              })}
            </svg>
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
                onClick={() => setSelectedNodeId(`table:${table}`)}
              >
                {table}
              </button>
            ))}
            <span className="muted">
              被 {contract.engines.length} 个实现读取 · 用于影响分析，不改变证据链方向
            </span>
          </div>

          <div className="lineage-foot">
            <span>
              <i className="legend-line" /> COVERS → EXECUTES → PRODUCES → RAISES → BLOCKS
            </span>
            <span className="muted">
              当前契约 {contract.id} · {contract.engines.length} 个实现
            </span>
          </div>
        </Card>

        <aside className="lineage-side">{renderSide()}</aside>
      </div>

      <Card
        title="契约覆盖矩阵"
        sub="按契约查看三引擎实现状态、最近结果与关联发现；点击行切换证据链"
        bodyClass="flush"
      >
        <div className="table-wrap coverage-table-wrap">
          <table className="table table-compact coverage-table">
            <thead>
              <tr>
                <th>契约</th>
                <th>实现</th>
                <th>PostgreSQL</th>
                <th>Hive</th>
                <th>Neo4j</th>
                <th>最近结果</th>
                <th>发现</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {caseCatalog.map((item) => {
                const row = runCaseResults.find((entry) => entry.id === item.id);
                const caseFindings = lineageDetails[item.id]?.findings ?? [];
                return (
                  <tr
                    key={item.id}
                    className={`clickable ${item.id === selectedCaseId ? 'row-selected' : ''}`}
                    onClick={() => selectCase(item.id)}
                  >
                    <td>
                      <div className="cell-main">
                        <span className="mono">{item.id}</span>
                        <strong>{item.title}</strong>
                      </div>
                    </td>
                    <td className="mono muted">{item.engines.length}</td>
                    {['postgres', 'hive', 'neo4j'].map((engine) => (
                      <td key={engine}>
                        {row?.[engine] ? (
                          <StatusBadge status={row[engine]} dot={false} />
                        ) : (
                          <span className="muted">—</span>
                        )}
                      </td>
                    ))}
                    <td>
                      <StatusBadge status={overallResult(item.id, caseCatalog, runCaseResults)} dot={false} />
                    </td>
                    <td>
                      {caseFindings.length > 0 ? (
                        <span className="finding-count">{caseFindings.length}</span>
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
