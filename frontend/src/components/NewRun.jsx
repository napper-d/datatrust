import { useState, useEffect } from 'react';
import Icon from './Icon.jsx';
import { Modal } from './ui.jsx';
const TRIGGERS = [
  { value: 'manual', label: '人工验收' },
  { value: 'ci', label: 'CI 触发' },
  { value: 'contract_change', label: '配置更新' }
];

export default function NewRunModal({ open, onClose, onCreate, suites, latestRun, busy }) {
  const [suiteId, setSuiteId] = useState('');
  const [trigger, setTrigger] = useState('manual');
  const [sutBuild, setSutBuild] = useState('');
  const [sutCommit, setSutCommit] = useState('');

  useEffect(() => {
    if (!open) return;
    setSuiteId(String(suites[0]?.id ?? ''));
    setTrigger('manual');
    setSutBuild(latestRun?.sutBuild === '—' ? '' : (latestRun?.sutBuild ?? ''));
    setSutCommit(latestRun?.sutCommit === '—' ? '' : (latestRun?.sutCommit ?? ''));
  }, [open, suites, latestRun?.runId]);

  const suite = suites.find((item) => String(item.id) === suiteId) ?? suites[0] ?? null;
  const contractVersion = suite ? `${suite.name}@${suite.version}` : '—';

  return (
    <Modal
      open={open}
      title="新建测试"
      onClose={onClose}
      footer={
        <>
          <button type="button" className="btn" onClick={onClose}>
            取消
          </button>
          <button
            type="button"
            className="btn primary"
            disabled={!suite || busy}
            onClick={() => onCreate({ suiteId: suite?.id, trigger, contractVersion, sutBuild, sutCommit })}
          >
            <Icon name="zap" size={16} />
            {busy ? '提交中…' : '启动测试'}
          </button>
        </>
      }
    >
      <label className="form-field">
        <span>测试配置</span>
        <select value={suiteId} onChange={(event) => setSuiteId(event.target.value)}>
          {suites.length === 0 && <option value="">尚未导入套件</option>}
          {suites.map((item) => (
            <option value={String(item.id)} key={item.id}>
              {item.name}（{item.cases} 个用例 · {item.implementations} 条查询）
            </option>
          ))}
        </select>
      </label>

      <details>
        <summary>高级设置</summary>
        <div className="form-row">
          <label className="form-field">
            <span>配置版本</span>
            <input value={contractVersion} readOnly />
          </label>
          <label className="form-field">
            <span>被测构建</span>
            <input
              value={sutBuild}
              onChange={(event) => setSutBuild(event.target.value)}
              placeholder="etl-2026.12.10"
            />
          </label>
        </div>

        <label className="form-field">
          <span>被测提交</span>
          <input
            value={sutCommit}
            onChange={(event) => setSutCommit(event.target.value)}
            placeholder="a1b2c3d"
          />
        </label>

        <div className="form-field">
          <span>触发方式</span>
          <div className="radio-row">
            {TRIGGERS.map((item) => (
              <label className={trigger === item.value ? 'active' : ''} key={item.value}>
                <input
                  type="radio"
                  name="trigger"
                  value={item.value}
                  checked={trigger === item.value}
                  onChange={() => setTrigger(item.value)}
                />
                {item.label}
              </label>
            ))}
          </div>
        </div>
      </details>
    </Modal>
  );
}
