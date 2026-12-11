import { useEffect, useMemo, useState } from 'react';
import Icon from '../components/Icon.jsx';
import {
  Badge,
  Drawer,
  Field,
  Modal,
  PageHead,
  Segmented,
  StatusBadge
} from '../components/ui.jsx';

const COLUMNS = [
  { status: 'OPEN', label: '待处理', tone: 'red' },
  { status: 'FIXING', label: '处理中', tone: 'blue' },
  { status: 'ACCEPTED', label: '已接受', tone: 'gray' },
  { status: 'CLOSED', label: '已关闭', tone: 'green' }
];

const OWNERS = [
  { value: 'ALL', label: '全部' },
  { value: 'M1', label: 'M1' },
  { value: 'M2', label: 'M2' },
  { value: 'M3', label: 'M3' },
  { value: 'M4', label: 'M4' }
];

function nextAction(status) {
  if (status === 'OPEN') return { label: '开始处理', next: 'FIXING', tone: 'primary' };
  if (status === 'FIXING') return { label: '标记已关闭', next: 'CLOSED', tone: 'primary' };
  return { label: '重新打开', next: 'OPEN', tone: '' };
}

export default function Findings({ items, cases = [], run, onPatch, onCreate, notify }) {
  const [owner, setOwner] = useState('ALL');
  const [selectedId, setSelectedId] = useState(null);
  const [query, setQuery] = useState('');
  const [creating, setCreating] = useState(false);
  const [busy, setBusy] = useState(false);
  const [form, setForm] = useState({
    title: '',
    severity: 'MEDIUM',
    caseId: '',
    engine: '',
    description: ''
  });

  const selected = items.find((item) => item.id === selectedId) ?? null;
  const openCount = items.filter((item) => ['OPEN', 'FIXING'].includes(item.status)).length;
  const highCount = items.filter(
    (item) => item.severity === 'HIGH' && item.status !== 'CLOSED'
  ).length;
  const acceptedCount = items.filter((item) => item.status === 'ACCEPTED').length;
  const closedCount = items.filter((item) => item.status === 'CLOSED').length;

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
    onPatch(issue, action.next);
  };

  useEffect(() => {
    if (!creating) return;
    setForm({ title: '', severity: 'MEDIUM', caseId: '', engine: '', description: '' });
  }, [creating]);

  const submit = async () => {
    if (!form.title.trim() || busy) return;
    setBusy(true);
    try {
      await onCreate({
        ...form,
        title: form.title.trim(),
        description: form.description.trim(),
        runId: run?.runId ?? null
      });
      setCreating(false);
    } catch (err) {
      notify(`登记失败：${err.message}`, 'error');
    } finally {
      setBusy(false);
    }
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
              onClick={() => setCreating(true)}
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
          <span>已关闭</span>
          <strong className="tone-green-text">{closedCount}</strong>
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
                      {issue.caseId && <Badge tone="gray">{issue.caseId}</Badge>}
                      {issue.engine && <Badge tone="gray">{issue.engine}</Badge>}
                      {issue.source === 'manual' && <Badge tone="blue">人工</Badge>}
                    </div>
                    <div className="issue-card-foot">
                      <span>{issue.owner}</span>
                      <span className="muted mono">{issue.meta}</span>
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
                <Icon name={selected.status === 'CLOSED' ? 'refresh' : 'check'} size={16} />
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

      <Modal
        open={creating}
        title="人工登记发现"
        sub="自动建单来自失败的差异；这里记录人工发现，登记后进入“待处理”。"
        onClose={() => setCreating(false)}
        footer={
          <>
            <button type="button" className="btn" onClick={() => setCreating(false)}>
              取消
            </button>
            <button
              type="button"
              className="btn primary"
              disabled={!form.title.trim() || busy}
              onClick={submit}
            >
              <Icon name="check" size={16} />
              {busy ? '提交中…' : '登记发现'}
            </button>
          </>
        }
      >
        <label className="form-field">
          <span>标题</span>
          <input
            value={form.title}
            onChange={(event) => setForm({ ...form, title: event.target.value })}
            placeholder="例如：B01 在 PostgreSQL 上缺 2019 年"
          />
        </label>

        <div className="form-row">
          <label className="form-field">
            <span>关联用例</span>
            <select
              value={form.caseId}
              onChange={(event) => setForm({ ...form, caseId: event.target.value })}
            >
              <option value="">不绑定用例</option>
              {cases.map((item) => (
                <option value={item.id} key={item.id}>
                  {item.id} · {item.title}
                </option>
              ))}
            </select>
          </label>
          <label className="form-field">
            <span>引擎</span>
            <select
              value={form.engine}
              onChange={(event) => setForm({ ...form, engine: event.target.value })}
            >
              <option value="">不指定引擎</option>
              <option value="postgres">PostgreSQL</option>
              <option value="hive">Hive / Spark</option>
              <option value="neo4j">Neo4j</option>
            </select>
          </label>
        </div>

        <div className="form-row">
          <label className="form-field">
            <span>严重级别</span>
            <select
              value={form.severity}
              onChange={(event) => setForm({ ...form, severity: event.target.value })}
            >
              <option value="HIGH">高</option>
              <option value="MEDIUM">中</option>
              <option value="LOW">低</option>
            </select>
          </label>
          <label className="form-field">
            <span>绑定运行</span>
            <input value={run ? `${run.id} · ${run.contractVersion}` : '不绑定运行'} readOnly />
          </label>
        </div>

        <label className="form-field">
          <span>描述</span>
          <textarea
            rows={3}
            value={form.description}
            onChange={(event) => setForm({ ...form, description: event.target.value })}
            placeholder="复现步骤、期望结果、影响范围"
          />
        </label>
      </Modal>
    </div>
  );
}
