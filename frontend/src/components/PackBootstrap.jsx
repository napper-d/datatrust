import { useCallback, useEffect, useRef, useState } from 'react';
import * as api from '../api/client.js';
import Icon from './Icon.jsx';
import { Badge } from './ui.jsx';

const POLL_MS = 1500;

const LOADER_LABEL = {
  pg: 'PostgreSQL',
  hive: 'Hive/Spark',
  neo4j: 'Neo4j',
  script: '脚本'
};

const STATUS_LABEL = {
  RUNNING: '装载中…',
  SUCCEEDED: '装载成功',
  FAILED: '装载失败'
};

const STATUS_TONE = {
  RUNNING: 'amber',
  SUCCEEDED: 'green',
  FAILED: 'red'
};

/**
 * 一个契约包的一键装载区：读取 packs/<id>/bootstrap.yaml，展示步骤，
 * 通过后端弹出原生目录选择框选数据目录，异步执行并轮询日志。
 */
export default function PackBootstrap({ pack, onDone, notify }) {
  const [plan, setPlan] = useState(null);
  const [planError, setPlanError] = useState(null);
  const [loadingPlan, setLoadingPlan] = useState(true);
  const [dataDir, setDataDir] = useState('');
  const [etlRepo, setEtlRepo] = useState('');
  const [selected, setSelected] = useState([]);
  const [force, setForce] = useState(false);
  const [job, setJob] = useState(null);
  const [starting, setStarting] = useState(false);
  const [picking, setPicking] = useState(null);
  const logRef = useRef(null);
  const notifyRef = useRef(notify);
  const doneRef = useRef(onDone);
  notifyRef.current = notify;
  doneRef.current = onDone;

  const loadPlan = useCallback(async () => {
    setLoadingPlan(true);
    setPlanError(null);
    try {
      const result = await api.getPackBootstrap(pack.id);
      setPlan(result);
      setSelected(result.steps.map((step) => step.id));
      setDataDir((current) => current || result.defaultDataDir || '');
      setEtlRepo((current) => current || result.defaultEtlRepo || '');
      if (result.latestJob) setJob(result.latestJob);
    } catch (err) {
      setPlanError(err.message ?? String(err));
    } finally {
      setLoadingPlan(false);
    }
  }, [pack.id]);

  useEffect(() => {
    loadPlan();
  }, [loadPlan]);

  const jobId = job?.jobId;
  const jobStatus = job?.status;

  // 任务运行中时轮询状态与日志；结束后提示并刷新 pack 就绪状态。
  useEffect(() => {
    if (!jobId || jobStatus !== 'RUNNING') return undefined;
    let cancelled = false;
    const timer = window.setInterval(async () => {
      try {
        const next = await api.getBootstrapJob(pack.id, jobId);
        if (cancelled) return;
        setJob(next);
        if (next.status !== 'RUNNING') {
          window.clearInterval(timer);
          if (next.status === 'SUCCEEDED') {
            notifyRef.current(`数据装载完成（${next.steps.join(' / ')}）`, 'success');
          } else {
            notifyRef.current(`数据装载失败（exit ${next.exitCode ?? '?'}），看日志定位`, 'error');
          }
          doneRef.current?.();
        }
      } catch (err) {
        if (cancelled) return;
        window.clearInterval(timer);
        notifyRef.current(err.message ?? String(err), 'error');
      }
    }, POLL_MS);
    return () => {
      cancelled = true;
      window.clearInterval(timer);
    };
  }, [pack.id, jobId, jobStatus]);

  useEffect(() => {
    const el = logRef.current;
    if (el) el.scrollTop = el.scrollHeight;
  }, [job?.log]);

  const pick = async (field) => {
    setPicking(field);
    try {
      const result = await api.chooseDirectory({
        title:
          field === 'dataDir'
            ? '选择数据目录（含 data/sample.sqlite 或 ETL 仓库）'
            : '选择 ETL 仓库目录',
        initialDir: field === 'dataDir' ? dataDir : etlRepo
      });
      if (result?.selected && result.path) {
        if (field === 'dataDir') setDataDir(result.path);
        else setEtlRepo(result.path);
      }
    } catch (err) {
      notify(err.message ?? String(err), 'error');
    } finally {
      setPicking(null);
    }
  };

  const openDir = async (path, label) => {
    if (!path) {
      notify(`还没有填写${label}`, 'info');
      return;
    }
    try {
      await api.openDirectory(path);
    } catch (err) {
      notify(err.message ?? String(err), 'error');
    }
  };

  const toggleStep = (id) => {
    setSelected((current) =>
      current.includes(id) ? current.filter((item) => item !== id) : [...current, id]
    );
  };

  const start = async () => {
    setStarting(true);
    try {
      const ordered = (plan?.steps ?? [])
        .map((step) => step.id)
        .filter((id) => selected.includes(id));
      const created = await api.startPackBootstrap(pack.id, {
        dataDir: dataDir.trim(),
        etlRepo: etlRepo.trim(),
        steps: ordered,
        force
      });
      setJob(created);
      notify(`已启动装载任务 ${created.jobId}`, 'info');
    } catch (err) {
      notify(err.message ?? String(err), 'error');
    } finally {
      setStarting(false);
    }
  };

  if (loadingPlan && !plan) {
    return (
      <div className="pack-bootstrap">
        <p className="pack-hint">正在读取 bootstrap.yaml…</p>
      </div>
    );
  }

  if (planError) {
    return (
      <div className="pack-bootstrap">
        <p className="pack-hint">读取装载计划失败：{planError}</p>
        <div className="pack-actions">
          <button type="button" className="btn" onClick={loadPlan}>
            <Icon name="refresh" size={16} />
            重试
          </button>
        </div>
      </div>
    );
  }

  if (!plan?.available) {
    return (
      <div className="pack-bootstrap">
        <p className="pack-hint">
          {plan?.message || '该契约包没有 bootstrap.yaml，无法在页面一键装载。'}
        </p>
      </div>
    );
  }

  const running = job?.status === 'RUNNING';
  const selectedCount = selected.length;

  return (
    <div className="pack-bootstrap">
      <p className="pack-hint">
        {plan.description || '按 bootstrap.yaml 的步骤装载数据。'}
        装载会重建/覆盖目标数据；请先确认 Docker 容器（postgres / neo4j / spark）已启动。
      </p>

      <div className="pack-field">
        <label htmlFor={`boot-data-${pack.id}`}>数据目录</label>
        <div className="pack-field-row">
          <input
            id={`boot-data-${pack.id}`}
            type="text"
            className="mono"
            value={dataDir}
            onChange={(event) => setDataDir(event.target.value)}
            placeholder="例如 D:\path\to\amazon-movie-warehouse"
            disabled={running}
            spellCheck={false}
          />
          <button
            type="button"
            className="btn"
            onClick={() => pick('dataDir')}
            disabled={picking != null || running}
          >
            <Icon name="file" size={15} />
            {picking === 'dataDir' ? '选择中…' : '选择目录…'}
          </button>
          <button
            type="button"
            className="btn"
            onClick={() => openDir(dataDir, '数据目录')}
            disabled={running}
          >
            <Icon name="external" size={15} />
            打开目录
          </button>
        </div>
      </div>

      <div className="pack-field">
        <label htmlFor={`boot-etl-${pack.id}`}>ETL 仓库目录（可选，留空 = 同数据目录）</label>
        <div className="pack-field-row">
          <input
            id={`boot-etl-${pack.id}`}
            type="text"
            className="mono"
            value={etlRepo}
            onChange={(event) => setEtlRepo(event.target.value)}
            placeholder="例如 D:\path\to\amazon-movie-warehouse"
            disabled={running}
            spellCheck={false}
          />
          <button
            type="button"
            className="btn"
            onClick={() => pick('etlRepo')}
            disabled={picking != null || running}
          >
            <Icon name="file" size={15} />
            {picking === 'etlRepo' ? '选择中…' : '选择目录…'}
          </button>
          <button
            type="button"
            className="btn"
            onClick={() => openDir(etlRepo, 'ETL 仓库目录')}
            disabled={running}
          >
            <Icon name="external" size={15} />
            打开目录
          </button>
        </div>
      </div>

      <div className="pack-steps">
        {plan.steps.map((step) => (
          <label className="pack-step" key={step.id}>
            <input
              type="checkbox"
              checked={selected.includes(step.id)}
              onChange={() => toggleStep(step.id)}
              disabled={running}
            />
            <Badge tone="gray">{LOADER_LABEL[step.loader] ?? step.loader}</Badge>
            <span className="pack-step-id mono">{step.id}</span>
            <span className="pack-check-detail">{step.description}</span>
          </label>
        ))}
      </div>

      <label className="pack-force">
        <input
          type="checkbox"
          checked={force}
          onChange={(event) => setForce(event.target.checked)}
          disabled={running}
        />
        强制重建（忽略库名守卫 / 重新导出 parquet）
      </label>

      <div className="pack-actions pack-actions-left">
        <button
          type="button"
          className="btn primary"
          onClick={start}
          disabled={starting || running || selectedCount === 0}
        >
          <Icon name="play" size={15} />
          {running ? '装载中…' : starting ? '启动中…' : '一键装载数据'}
        </button>
        <button type="button" className="btn" onClick={loadPlan} disabled={loadingPlan || running}>
          <Icon name="refresh" size={16} />
          刷新计划
        </button>
        {selectedCount === 0 && <span className="pack-hint">至少勾选一个步骤</span>}
      </div>

      {job && (
        <div className="pack-job">
          <div className="pack-job-head">
            <Badge tone={STATUS_TONE[job.status] ?? 'gray'} dot>
              {STATUS_LABEL[job.status] ?? job.status}
            </Badge>
            <span className="pack-job-meta mono">
              {job.jobId}
              {job.exitCode != null ? ` · exit ${job.exitCode}` : ''}
            </span>
            {job.truncated && <span className="pack-job-meta">日志过长，仅显示最后一段</span>}
          </div>
          <pre className="pack-log" ref={logRef}>
            {job.log || '（等待输出…）'}
          </pre>
          {job.command?.length > 0 && (
            <details className="pack-cmd">
              <summary>执行的命令</summary>
              <code>{job.command.join(' ')}</code>
            </details>
          )}
        </div>
      )}
    </div>
  );
}
