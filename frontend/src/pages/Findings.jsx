import { useMemo, useState } from 'react';
import Icon from '../components/Icon.jsx';
import { Badge, Card, Drawer, Field, PageHead, Segmented, StatusBadge } from '../components/ui.jsx';

const COLUMNS = [
  { status: 'OPEN', label: '待处理', tone: 'red' },
  { status: 'IN_PROGRESS', label: '处理中', tone: 'blue' },
  { status: 'ACCEPTED', label: '已接受', tone: 'gray' },
  { status: 'RESOLVED', label: '已解决', tone: 'green' }
];

const OWNERS = [
  { value: 'ALL', label: '全部' },
  { value: 'M1', label: 'M1' },
  { value: 'M2', label: 'M2' },
  { value: 'M3', label: 'M3' },
  { value: 'M4', label: 'M4' }
];

function nextAction(status) {
  if (status === 'OPEN') return { label: '开始处理', next: 'IN_PROGRESS', tone: 'primary' };
  if (status === 'IN_PROGRESS') return { label: '标记已解决', next: 'RESOLVED', tone: 'primary' };
  return { label: '重新打开', next: 'OPEN', tone: '' };
}

export default function Findings({ items, setItems, notify }) {
  const [owner, setOwner] = useState('ALL');
  const [selectedId, setSelectedId] = useState(null);
  const [query, setQuery] = useState('');

  const selected = items.find((item) => item.id === selectedId) ?? null;
  const openCount = items.filter((item) => ['OPEN', 'IN_PROGRESS'].includes(item.status)).length;
  const highCount = items.filter(
    (item) => item.severity === 'HIGH' && item.status !== 'RESOLVED'
  ).length;
  const acceptedCount = items.filter((item) => item.status === 'ACCEPTED').length;
  const resolvedCount = items.filter((item) => item.status === 'RESOLVED').length;

  const filtered = useMemo(
    () =>
      items.filter((item) => {
        const matchOwner = owner === 'ALL' || item.owner === owner;
        const text = `${item.id} ${item.title} ${item.caseId} ${item.contractVersion}`.toLowerCase();
        return matchOwner && text.includes(query.toLowerCase());
      }),
    [items, owner, query]
  );

  const move = (issue) => {
    const action = nextAction(issue.status);
    setItems((previous) =>
      previous.map((item) =>
        item.id === issue.id
          ? {
              ...item,
              status: action.next,
              lastSeenAt: '刚刚',
              timeline: [
                ...item.timeline,
                {
                  time: '刚刚',
                  text:
                    action.next === 'RESOLVED'
                      ? '标记为已解决。'
                      : action.next === 'OPEN'
                        ? '重新打开发现。'
                        : '开始处理。',
                  actor: item.owner
                }
              ]
            }
          : item
      )
    );
    notify(
      `${issue.id} 已更新为 ${
        action.next === 'RESOLVED' ? '已解决' : action.next === 'OPEN' ? '待处理' : '处理中'
      }`,
      'success'
    );
  };

  return (
    <div className="page">
      <PageHead
        eyebrow="治理"
        title="测试发现"
        sub="由失败的差异或证据项自动登记，绑定契约版本、运行与被测实现，跟踪到关闭。"
        actions={
          <>
            <button
              type="button"
              className="btn"
              onClick={() => notify('发现列表已导出（演示）', 'success')}
            >
              <Icon name="download" size={16} />
              导出
            </button>
            <button
              type="button"
              className="btn primary"
              onClick={() => notify('新建发现表单（演示）', 'info')}
            >
              <Icon name="plus" size={16} />
              新建发现
            </button>
          </>
        }
      />

      <div className="stat-strip stat-strip-4">
        <div className="stat-tile">
          <span>未关闭</span>
          <strong>{openCount}</strong>
          <small>待处理 + 处理中</small>
        </div>
        <div className="stat-tile">
          <span>高优先级</span>
          <strong className="tone-red-text">{highCount}</strong>
          <small>阻塞一致性证据</small>
        </div>
        <div className="stat-tile">
          <span>已接受</span>
          <strong>{acceptedCount}</strong>
          <small>记录口径，不修复</small>
        </div>
        <div className="stat-tile">
          <span>已解决</span>
          <strong className="tone-green-text">{resolvedCount}</strong>
          <small>最近一次复现前关闭</small>
        </div>
      </div>

      <div className="toolbar">
        <Segmented options={OWNERS} value={owner} onChange={setOwner} size="sm" />
        <div className="search">
          <Icon name="search" size={16} />
          <input
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            placeholder="搜索发现 ID、标题、用例或契约"
            aria-label="搜索发现"
          />
        </div>
        <span className="toolbar-count">{filtered.length} 个发现</span>
      </div>

      <div className="kanban">
        {COLUMNS.map((column) => {
          const columnItems = filtered.filter((item) => item.status === column.status);
          return (
            <div className={`kanban-col kanban-${column.status.toLowerCase()}`} key={column.status}>
              <div className="kanban-head">
                <span className="kanban-title">
                  <i className={`legend-dot tone-${column.tone}`} />
                  {column.label}
                  <span className="kanban-count">{columnItems.length}</span>
                </span>
                <button type="button" className="icon-btn" aria-label={`在${column.label}中新建`}>
                  <Icon name="plus" size={15} />
                </button>
              </div>
              <div className="kanban-list">
                {columnItems.map((issue) => (
                  <button
                    type="button"
                    className={`issue-card issue-${issue.severity.toLowerCase()}`}
                    key={issue.id}
                    onClick={() => setSelectedId(issue.id)}
                  >
                    <div className="issue-card-top">
                      <span className="mono">{issue.id}</span>
                      <StatusBadge status={issue.severity} dot={false} />
                    </div>
                    <strong className="issue-card-title">{issue.title}</strong>
                    <div className="issue-card-tags">
                      <Badge tone="gray">{issue.caseId}</Badge>
                      <Badge tone="gray">{issue.engine}</Badge>
                    </div>
                    <div className="issue-card-foot">
                      <span>{issue.owner}</span>
                      <span className="muted mono">
                        v{issue.contractVersion.split('@')[1]} · {issue.lastSeenRun.slice(-4)}
                      </span>
                    </div>
                  </button>
                ))}
                {columnItems.length === 0 && <div className="kanban-empty">没有匹配的发现</div>}
              </div>
            </div>
          );
        })}
      </div>

      <Drawer
        open={Boolean(selected)}
        title={selected ? selected.title : ''}
        sub={selected ? `${selected.id} · ${selected.caseId} · ${selected.engine}` : ''}
        onClose={() => setSelectedId(null)}
        footer={
          selected && (
            <>
              <button
                type="button"
                className="btn"
                onClick={() => notify('发现链接已复制（演示）', 'info')}
              >
                <Icon name="link" size={16} />
                复制链接
              </button>
              <button
                type="button"
                className={`btn ${nextAction(selected.status).tone}`}
                onClick={() => move(selected)}
              >
                <Icon name={selected.status === 'RESOLVED' ? 'refresh' : 'check'} size={16} />
                {nextAction(selected.status).label}
              </button>
            </>
          )
        }
      >
        {selected && (
          <>
            <div className="drawer-status">
              <StatusBadge status={selected.status} />
              <StatusBadge status={selected.severity} dot={false} />
              <span className="drawer-status-spacer" />
              <span className="muted">负责人 {selected.owner}</span>
            </div>

            <div className="detail-block">
              <span className="detail-label">发现描述</span>
              <p>{selected.description}</p>
            </div>

            <div className="detail-block">
              <span className="detail-label">影响范围</span>
              <p>{selected.impact}</p>
            </div>

            <div className="meta-grid">
              <Field label="关联用例">{selected.caseId}</Field>
              <Field label="引擎">{selected.engine}</Field>
              <Field label="契约版本">{selected.contractVersion}</Field>
              <Field label="证据">{selected.evidence}</Field>
              <Field label="首次运行">{selected.firstSeenRun}</Field>
              <Field label="最近运行">{selected.lastSeenRun}</Field>
              <Field label="首次发现">{selected.firstSeenAt}</Field>
              <Field label="最近复现">{selected.lastSeenAt}</Field>
            </div>

            <h3 className="section-label">处理记录</h3>
            <ol className="timeline">
              {selected.timeline.map((entry, index) => (
                <li key={`${entry.time}-${index}`}>
                  <span className="timeline-dot" />
                  <div>
                    <strong>{entry.text}</strong>
                    <span>
                      {entry.actor} · {entry.time}
                    </span>
                  </div>
                </li>
              ))}
            </ol>
          </>
        )}
      </Drawer>
    </div>
  );
}
