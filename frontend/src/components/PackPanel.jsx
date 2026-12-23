import { useState } from 'react';
import Icon from './Icon.jsx';
import QueryDraft from './QueryDraft.jsx';
import PackBootstrap from './PackBootstrap.jsx';
import { Badge, Drawer } from './ui.jsx';

const LAYOUT = `packs/
└── <pack-id>/
    ├── suite.yaml           用例、参数、tables、输出列、key、golden 路径
    ├── golden/<CASE>.json   参考答案（独立核对）
    ├── queries/<engine>/*   SQL / Cypher 查询正文
    ├── engines/<name>.yaml  引擎连接（密码写 \${ENV:default} 占位）
    ├── rules.yaml           数据质量断言（可选 engine）
    ├── gate.yaml            验收策略
    ├── bootstrap.yaml       页面/脚本一键装载步骤
    └── bootstrap/           建表 / 派生表 / Hive DDL 等数据文件`;

const TONE = {
  OK: 'green',
  PARTIAL: 'amber',
  WARN: 'amber',
  MISSING: 'red',
  ERROR: 'red'
};

/**
 * 数据管理面板。
 *
 * <p>契约本身是磁盘上的文件（git 管版本、能评审），所以这里不做在线表单，
 * 只回答三件事：文件该放哪、现在差什么、怎么一键把数据装好。差什么由 GET /api/packs 逐个文件核对；
 * 一键装载读取 packs/<id>/bootstrap.yaml，由后端弹出原生目录选择框并异步执行。
 */
export default function PackPanel({ open, onClose, packs, onRefresh, onImport, notify }) {
  const [busy, setBusy] = useState(null);
  const [scanning, setScanning] = useState(false);
  const [draftOpen, setDraftOpen] = useState(false);
  const [bootOpen, setBootOpen] = useState(null);

  const rescan = async () => {
    setScanning(true);
    try {
      await onRefresh();
      notify('已重新扫描 packs/ 目录', 'success');
    } catch (err) {
      notify(err.message ?? String(err), 'error');
    } finally {
      setScanning(false);
    }
  };

  const importOne = async (pack) => {
    setBusy(pack.id);
    try {
      const result = await onImport(pack.id);
      notify(`已导入 ${pack.id}：${result.cases} 用例 / ${result.implementations} 实现`, 'success');
    } catch (err) {
      notify(err.message ?? String(err), 'error');
    } finally {
      setBusy(null);
    }
  };

  const hasBootstrap = (pack) =>
    pack.checks?.some((check) => check.label === 'bootstrap.yaml' && check.status === 'OK');

  return (
    <Drawer
      open={open}
      title="数据管理"
      onClose={onClose}
      width={720}
      footer={
        <button type="button" className="btn" onClick={rescan} disabled={scanning}>
          <Icon name="refresh" size={16} />
          {scanning ? '扫描中…' : '重新扫描'}
        </button>
      }
    >
      <div className="pack-panel">
        <details className="pack-section">
          <summary>如何添加数据包</summary>
          <p className="pack-hint">
            在仓库根的 <code>packs/</code> 下新建一个目录，目录名就是 <code>packId</code>。 可以从{' '}
            <code>packs/_template/</code> 复制一份最小模板，或参考 <code>docs/extending.md</code>。
            放好后点「重新扫描」，下面的检查会逐项核对，齐了再点「导入」或「装载数据」。
          </p>
          <pre className="pack-layout">{LAYOUT}</pre>
          <p className="pack-hint">
            命令行等价操作：<code>python scripts/check_pack.py &lt;pack-id&gt;</code> 校验文件；
            <code>
              powershell -File scripts/bootstrap_pack.ps1 -Pack &lt;pack-id&gt; -DataDir &lt;目录&gt;
            </code>{' '}
            装载数据。 同一 <code>dataset + name + version</code> 重复导入只更新结构，不会产生新套件。
          </p>
        </details>

        <section className="pack-section">
          <h4>可用数据包</h4>
          {packs.length === 0 ? (
            <p className="pack-hint">
              没有发现任何 pack。确认 <code>packs/&lt;id&gt;/suite.yaml</code> 存在后点「重新扫描」。
            </p>
          ) : (
            packs.map((pack) => (
              <article className="pack-card" key={pack.id}>
                <div className="pack-card-head">
                  <div>
                    <strong>{pack.id}</strong>
                    <span className="pack-version mono">v{pack.version}</span>
                  </div>
                  <Badge tone={pack.imported ? 'green' : 'gray'}>
                    {pack.imported ? `已导入 · #${pack.suiteId}` : '未导入'}
                  </Badge>
                </div>
                <div className="pack-path mono">{pack.path}</div>

                <details open={pack.checks.some((c) => c.status !== 'OK')}>
                  <summary>
                    文件检查 · {pack.checks.filter((c) => c.status === 'OK').length} / {pack.checks.length}{' '}
                    通过
                  </summary>
                  <ul className="pack-checks">
                    {pack.checks.map((check) => (
                      <li key={check.label === 'golden' ? '参考答案' : check.label}>
                        <Badge tone={TONE[check.status] ?? 'gray'} dot>
                          {check.label}
                        </Badge>
                        <span className="pack-check-detail">{check.detail}</span>
                      </li>
                    ))}
                  </ul>
                </details>

                {pack.missingTotal > 0 && (
                  <details className="pack-missing">
                    <summary>
                      还缺 {pack.missingTotal} 个文件
                      {pack.missingTotal > pack.missing.length
                        ? `（只列出前 ${pack.missing.length} 个）`
                        : ''}
                    </summary>
                    <ul>
                      {pack.missing.map((file) => (
                        <li key={file} className="mono">
                          {file}
                        </li>
                      ))}
                    </ul>
                  </details>
                )}

                <div className="pack-actions">
                  {pack.id === 'movie-dw' && (
                    <button
                      type="button"
                      className="btn"
                      aria-expanded={draftOpen}
                      onClick={() => {
                        setBootOpen(null);
                        setDraftOpen(!draftOpen);
                      }}
                    >
                      {draftOpen ? '收起草稿' : 'AI 生成查询草稿'}
                    </button>
                  )}
                  <button
                    type="button"
                    className="btn"
                    onClick={() => {
                      setDraftOpen(false);
                      setBootOpen(bootOpen === pack.id ? null : pack.id);
                    }}
                  >
                    <Icon name="database" size={15} />
                    {bootOpen === pack.id ? '收起装载' : hasBootstrap(pack) ? '装载数据' : '数据装载'}
                  </button>
                  <button
                    type="button"
                    className="btn primary"
                    onClick={() => importOne(pack)}
                    disabled={busy === pack.id}
                  >
                    {busy === pack.id ? '导入中…' : pack.imported ? '重新导入' : '导入'}
                  </button>
                </div>

                {pack.id === 'movie-dw' && draftOpen && <QueryDraft />}
                {bootOpen === pack.id && <PackBootstrap pack={pack} onDone={onRefresh} notify={notify} />}
              </article>
            ))
          )}
        </section>
      </div>
    </Drawer>
  );
}
