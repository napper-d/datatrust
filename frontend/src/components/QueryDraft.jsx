import { useEffect, useState } from 'react';
import { downloadQueryDraft, getDraftStatus } from '../api/client.js';

const ENGINES = { postgres: 'PostgreSQL', hive: 'Hive', neo4j: 'Neo4j' };

export default function QueryDraft() {
  const [enabled, setEnabled] = useState(null);
  const [engines, setEngines] = useState(Object.keys(ENGINES));
  const [requirement, setRequirement] = useState('');
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');

  useEffect(() => {
    getDraftStatus().then((result) => setEnabled(result.enabled))
      .catch(() => setMessage('暂时无法获取模型状态，请稍后重新打开。'));
  }, []);

  function toggle(id) {
    setMessage('');
    setEngines((current) => current.includes(id) ? current.filter((e) => e !== id) : [...current, id]);
  }

  async function submit(event) {
    event.preventDefault();
    setBusy(true);
    setMessage('');
    try {
      const zip = await downloadQueryDraft({ engines, requirement: requirement.trim() });
      const link = document.createElement('a');
      link.href = URL.createObjectURL(zip);
      link.download = 'movie-dw-draft.zip';
      link.click();
      setTimeout(() => URL.revokeObjectURL(link.href), 30000);
      setMessage('已生成 ZIP。请审核查询并从独立来源补齐 Golden，再手动导入。');
    } catch (error) {
      setMessage(error.message);
    } finally {
      setBusy(false);
    }
  }

  if (!enabled) return (
    <p className="pack-hint" role="status">
      {message || (enabled === null ? '检查模型配置…' : '未配置 DeepSeek。请在后端设置 DATATRUST_AGENT_KEY 并重启，手动导入仍可用。')}
    </p>
  );

  return (
    <form className="pack-bootstrap" onSubmit={submit}>
      <div className="draft-engines" role="group" aria-label="目标引擎">
        {Object.entries(ENGINES).map(([id, label]) => (
          <label key={id}>
            <input type="checkbox" checked={engines.includes(id)} onChange={() => toggle(id)} disabled={busy} />
            {label}
          </label>
        ))}
      </div>
      <label className="form-field">
        查询需求
        <textarea rows={3} maxLength={1000} required disabled={busy} value={requirement}
          placeholder="例如，统计电影总数，按作品 ID 去重，输出 movie_count"
          onChange={(event) => { setRequirement(event.target.value); setMessage(''); }} />
      </label>
      <p className="pack-hint">需求和授权结构将发给 DeepSeek，请勿填写敏感信息。仅预检，不执行或导入。</p>
      <div className="pack-actions">
        <button type="submit" className="btn primary" disabled={busy || !engines.length || !requirement.trim()}>
          {busy ? '正在生成并预检…' : '生成并下载 ZIP'}
        </button>
      </div>
      {message && <p className="pack-hint" role="status">{message}</p>}
    </form>
  );
}
