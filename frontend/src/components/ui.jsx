import { useEffect } from 'react';
import Icon from './Icon.jsx';

const STATUS = {
  PASS: { label: '通过', tone: 'green' },
  WARN: { label: '告警', tone: 'amber' },
  FAIL: { label: '失败', tone: 'red' },
  ERROR: { label: '错误', tone: 'red' },
  BLOCK: { label: '阻断', tone: 'red' },
  // 运行自身的执行状态，和 Gate 结论分开：一次运行可以「已完成」但被 Gate 阻断。
  COMPLETED: { label: '已完成', tone: 'green' },
  FAILED: { label: '执行失败', tone: 'red' },
  CANCELLED: { label: '已取消', tone: 'gray' },
  RUNNING: { label: '运行中', tone: 'blue' },
  PENDING: { label: '待执行', tone: 'gray' },
  SKIPPED: { label: '跳过', tone: 'gray' },
  OPEN: { label: '待处理', tone: 'red' },
  FIXING: { label: '处理中', tone: 'blue' },
  ACCEPTED: { label: '已接受', tone: 'gray' },
  CLOSED: { label: '已关闭', tone: 'green' },
  UP: { label: '在线', tone: 'green' },
  DOWN: { label: '离线', tone: 'red' },
  FIXTURE: { label: '回放', tone: 'amber' },
  LIVE: { label: '实时', tone: 'green' },
  MATCH: { label: '一致', tone: 'green' },
  MISSING: { label: '缺失', tone: 'red' },
  EXTRA: { label: '多出', tone: 'violet' },
  MISMATCH: { label: '不一致', tone: 'amber' },
  HIGH: { label: '高', tone: 'red' },
  CRITICAL: { label: '严重', tone: 'red' },
  MEDIUM: { label: '中', tone: 'amber' },
  LOW: { label: '低', tone: 'gray' }
};

export function statusMeta(status) {
  return STATUS[status] ?? { label: status, tone: 'gray' };
}

export function Badge({ tone = 'gray', dot = false, children, className = '' }) {
  return (
    <span className={`badge badge-${tone} ${className}`}>
      {dot && <span className="badge-dot" />}
      {children}
    </span>
  );
}

export function StatusBadge({ status, dot = true, label }) {
  const meta = statusMeta(status);
  return (
    <Badge tone={meta.tone} dot={dot}>
      {label ?? meta.label}
    </Badge>
  );
}

export function PageHead({ eyebrow, title, sub, actions }) {
  return (
    <div className="page-head">
      <div>
        {eyebrow && <div className="eyebrow">{eyebrow}</div>}
        <h1 className="page-title">{title}</h1>
        {sub && <p className="page-sub">{sub}</p>}
      </div>
      {actions && <div className="page-actions">{actions}</div>}
    </div>
  );
}

export function Card({ title, sub, actions, children, className = '', bodyClass = '' }) {
  return (
    <section className={`card ${className}`}>
      {(title || actions) && (
        <div className="card-head">
          <div>
            {title && <h2 className="card-title">{title}</h2>}
            {sub && <p className="card-sub">{sub}</p>}
          </div>
          {actions && <div className="card-actions">{actions}</div>}
        </div>
      )}
      <div className={`card-body ${bodyClass}`}>{children}</div>
    </section>
  );
}

export function Kpi({ label, value, sub, icon, tone = 'indigo' }) {
  return (
    <div className="kpi">
      <div className={`kpi-icon tone-${tone}`}>
        <Icon name={icon} size={18} />
      </div>
      <div className="kpi-main">
        <div className="kpi-label">{label}</div>
        <div className="kpi-value">{value}</div>
        {sub && <div className="kpi-sub">{sub}</div>}
      </div>
    </div>
  );
}

export function Progress({ value, tone = 'indigo' }) {
  return (
    <div className="progress" role="progressbar" aria-valuenow={value} aria-valuemin={0} aria-valuemax={100}>
      <span className={`progress-bar tone-${tone}`} style={{ width: `${Math.min(100, value)}%` }} />
    </div>
  );
}

export function TrendChart({ data }) {
  const width = 620;
  const height = 190;
  const padX = 26;
  const padTop = 34;
  const padBottom = 34;
  const max = 100;
  const rates = data.map((item) => item.rate);
  // 纵轴下界随数据下探（不低于 0，按 25 对齐），避免低于 50% 的点画到坐标区外。
  const min = Math.min(50, Math.floor(Math.min(...rates) / 25) * 25);
  const ticks = [];
  for (let tick = max; tick >= min; tick -= 25) ticks.push(tick);
  const yOf = (rate) => padTop + ((max - rate) / (max - min)) * (height - padTop - padBottom);
  const points = data.map((item, index) => {
    const x = padX + (index * (width - padX * 2)) / Math.max(1, data.length - 1);
    return { ...item, x, y: yOf(item.rate) };
  });
  const line = points.map((point) => `${point.x},${point.y}`).join(' ');
  const baseline = height - padBottom;
  const area = `${padX},${baseline} ${line} ${width - padX},${baseline}`;
  const last = points[points.length - 1];
  // 数值气泡限制在 viewBox 内，避免顶部 100% 与最右侧被裁切。
  const pillW = 60;
  const pillH = 20;
  const pillX = last ? Math.min(width - 2 - pillW, Math.max(2, last.x - pillW / 2)) : 0;
  const pillY = last ? Math.max(2, last.y - 30) : 0;

  return (
    <div className="trend">
      <svg viewBox={`0 0 ${width} ${height}`} role="img" aria-label="最近运行通过率趋势">
        <defs>
          <linearGradient id="trendFill" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#4f46e5" stopOpacity="0.22" />
            <stop offset="100%" stopColor="#4f46e5" stopOpacity="0" />
          </linearGradient>
        </defs>
        {ticks.map((tick) => {
          const y = yOf(tick);
          return (
            <g key={tick}>
              <line x1={padX} y1={y} x2={width - padX} y2={y} className="trend-grid" />
              <text x={padX - 8} y={y + 3} className="trend-tick" textAnchor="end">
                {tick}
              </text>
            </g>
          );
        })}
        <polygon points={area} fill="url(#trendFill)" />
        <polyline points={line} className="trend-line" />
        {points.map((point) => (
          <g key={point.run}>
            <circle cx={point.x} cy={point.y} r="3.5" className="trend-dot" />
            <text x={point.x} y={height - 10} className="trend-label" textAnchor="middle">
              {point.run}
            </text>
          </g>
        ))}
        {last && (
          <g>
            <rect x={pillX} y={pillY} width={pillW} height={pillH} rx="6" className="trend-pill" />
            <text x={pillX + pillW / 2} y={pillY + 14} className="trend-pill-text" textAnchor="middle">
              {last.rate}%
            </text>
          </g>
        )}
      </svg>
    </div>
  );
}

export function ScoreRing({ value, label = '验收评分' }) {
  return (
    <div className="score-ring" style={{ '--score': `${value * 3.6}deg` }}>
      <div className="score-ring-inner">
        <strong>{value??'—'}</strong>
        <span>{label}</span>
      </div>
    </div>
  );
}

export function Segmented({ options, value, onChange, size = 'md' }) {
  return (
    <div className={`segmented segmented-${size}`} role="tablist">
      {options.map((option) => (
        <button
          key={option.value}
          type="button"
          role="tab"
          aria-selected={value === option.value}
          className={value === option.value ? 'active' : ''}
          onClick={() => onChange(option.value)}
        >
          {option.label}
          {option.count != null && <span className="seg-count">{option.count}</span>}
        </button>
      ))}
    </div>
  );
}

export function Modal({ open, title, sub, onClose, children, footer, width = 560 }) {
  useEffect(() => {
    if (!open) return undefined;
    const onKey = (event) => {
      if (event.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [open, onClose]);

  if (!open) return null;
  return (
    <div className="overlay" onMouseDown={(event) => event.target === event.currentTarget && onClose()}>
      <div className="modal" style={{ width }} role="dialog" aria-modal="true" aria-label={title}>
        <div className="modal-head">
          <div>
            <h2>{title}</h2>
            {sub && <p>{sub}</p>}
          </div>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="关闭">
            <Icon name="x" size={18} />
          </button>
        </div>
        <div className="modal-body">{children}</div>
        {footer && <div className="modal-foot">{footer}</div>}
      </div>
    </div>
  );
}

export function Drawer({ open, title, sub, onClose, children, footer, width = 540 }) {
  useEffect(() => {
    if (!open) return undefined;
    const onKey = (event) => {
      if (event.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [open, onClose]);

  if (!open) return null;
  return (
    <div className="overlay drawer-overlay" onMouseDown={(event) => event.target === event.currentTarget && onClose()}>
      <aside className="drawer" style={{ width }} role="dialog" aria-modal="true" aria-label={title}>
        <div className="drawer-head">
          <div>
            <h2>{title}</h2>
            {sub && <p>{sub}</p>}
          </div>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="关闭">
            <Icon name="x" size={18} />
          </button>
        </div>
        <div className="drawer-body">{children}</div>
        {footer && <div className="drawer-foot">{footer}</div>}
      </aside>
    </div>
  );
}

export function Toast({ toast }) {
  if (!toast) return null;
  const icon = toast.tone === 'success' ? 'check' : toast.tone === 'error' ? 'alert' : 'spark';
  return (
    <div className={`toast toast-${toast.tone ?? 'info'}`} role="status">
      <span className="toast-icon">
        <Icon name={icon} size={16} />
      </span>
      <span>{toast.message}</span>
    </div>
  );
}

export function Empty({ icon = 'search', title, sub }) {
  return (
    <div className="empty">
      <div className="empty-icon">
        <Icon name={icon} size={22} />
      </div>
      <strong>{title}</strong>
      {sub && <p>{sub}</p>}
    </div>
  );
}

export function Field({ label, children }) {
  return (
    <div className="field">
      <span className="field-label">{label}</span>
      <span className="field-value">{children}</span>
    </div>
  );
}
