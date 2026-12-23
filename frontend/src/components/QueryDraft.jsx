import { useEffect, useState } from 'react';
import { Sparkles, ArrowUpRight, Copy, ChevronLeft, Download, LoaderCircle } from 'lucide-react';
import { unzipSync, strFromU8 } from 'fflate';
import { downloadQueryDraft, getDraftStatus } from '../api/client';
import { nameOf, downloadBlob } from '../report/model';
import { DatabaseIcon } from '../report/art';
const engines = ['postgres', 'hive', 'neo4j'];
const examples = {
  电影总数: '统计电影总数，筛选 imdb_title_type 为 movie，按 entity_id 去重，输出 movie_count。',
  年度评论量与均分: '按年统计电影评论数量和平均评分，按年份升序排列。',
  各类型作品数: '统计每个电影类型下有多少部作品，按作品 ID 去重。'
};

async function readQueries(zip) {
  const bytes = new Uint8Array(await zip.arrayBuffer());
  const files = unzipSync(bytes, {
    filter: (f) =>
      f.originalSize < 256 * 1024 && /^queries\/(postgres|hive|neo4j)\/[^/]+\.(sql|cypher)$/.test(f.name)
  });
  return Object.fromEntries(
    Object.entries(files).map(([file, data]) => [file.split('/')[1], strFromU8(data)])
  );
}

export default function QueryDraft({ seed }) {
  const [text, setText] = useState(
    seed ? '查询' + seed.title + (seed.output.length ? '，返回 ' + seed.output.join('、') : '') + '。' : ''
  );
  const [db, setDb] = useState(seed?.engines.filter((x) => engines.includes(x)) || engines);
  const [enabled, enable] = useState(null),
    [busy, start] = useState(false);
  const [result, show] = useState(null),
    [tab, setTab] = useState(''),
    [copied, setCopied] = useState('');
  const [error, fail] = useState('');
  useEffect(() => {
    let stale = false;
    getDraftStatus()
      .then((v) => {
        if (!stale) enable(v.enabled);
      })
      .catch(() => {
        if (!stale) fail('无法读取模型配置，请稍后重新打开。');
      });
    return () => {
      stale = true;
    };
  }, []);
  async function submit(e) {
    e.preventDefault();
    if (busy || !enabled || !db.length || !text.trim()) return;
    start(true);
    fail('');
    try {
      const zip = await downloadQueryDraft({ engines: db, requirement: text.trim() });
      downloadBlob('movie-dw-draft.zip', zip);
      const queries = await readQueries(zip).catch(() => ({}));
      setTab(Object.keys(queries)[0]);
      show({ zip, queries });
    } catch (e) {
      fail(e.message);
    } finally {
      start(false);
    }
  }
  async function copy() {
    try {
      await navigator.clipboard.writeText(result.queries[tab]);
      setCopied('已复制');
    } catch {
      setCopied('请选中语句复制');
    }
  }
  if (result)
    return (
      <div className="writer">
        <div className="writer-head">
          <h2>草稿已生成</h2>
          <p>{text}</p>
        </div>
        {tab ? (
          <>
            <div className="seg">
              {Object.keys(result.queries).map((e) => (
                <button
                  key={e}
                  onClick={() => {
                    setTab(e);
                    setCopied('');
                  }}
                  aria-pressed={tab === e}
                >
                  {nameOf(e)}
                </button>
              ))}
            </div>
            <pre>{result.queries[tab]}</pre>
          </>
        ) : (
          <p>请下载压缩包查看语句。</p>
        )}
        <p>草稿已通过预检，尚未执行或导入。请审核查询，从独立来源补齐参考答案后手动导入。</p>
        <div className="row wrap">
          <button
            className="btn"
            onClick={() => {
              show(null);
              setCopied('');
            }}
          >
            <ChevronLeft />
            返回编辑
          </button>
          {tab && (
            <button className="btn" onClick={copy}>
              <Copy />
              {copied || '复制语句'}
            </button>
          )}
          <button className="btn primary" onClick={() => downloadBlob('movie-dw-draft.zip', result.zip)}>
            <Download />
            下载 ZIP
          </button>
        </div>
      </div>
    );
  return (
    <form className="writer" onSubmit={submit}>
      <div className="writer-head">
        <span className="magic">
          <Sparkles />
        </span>
        <h2>想查询什么数据？</h2>
        <p>电影数据仓库 · movie-dw</p>
      </div>
      <div className="writer-box">
        <textarea
          required
          disabled={busy}
          maxLength={1000}
          aria-label="查询需求"
          value={text}
          onChange={(e) => setText(e.target.value)}
          placeholder="输入你想了解的问题…"
        />
        <small>{text.length} / 1000</small>
      </div>
      <div className="suggestions">
        {Object.entries(examples).map(([label, value]) => (
          <button
            key={label}
            type="button"
            disabled={busy}
            className={text === value ? 'active' : ''}
            onClick={() => setText(value)}
          >
            {label}
            <ArrowUpRight size={13} />
          </button>
        ))}
      </div>
      <h3>选择数据库</h3>
      {engines.map((e) => (
        <label key={e} className="target-db">
          <DatabaseIcon e={e} />
          {nameOf(e)}
          <span className="space" />
          <input
            type="checkbox"
            disabled={busy}
            checked={db.includes(e)}
            onChange={() => setDb(db.includes(e) ? db.filter((d) => d !== e) : db.concat(e))}
          />
        </label>
      ))}
      <button type="submit" className="btn primary" disabled={!enabled || busy || !db.length || !text.trim()}>
        {busy ? <LoaderCircle className="spin" /> : <Sparkles />}
        {busy ? '正在生成并预检…' : '生成并下载 ZIP'}
      </button>
      <p>需求和授权的表结构将发给 DeepSeek，请勿填写敏感信息。只生成草稿，不执行或导入。</p>
      <div role="status">
        {error ? (
          <p className="red">{error}</p>
        ) : enabled === false ? (
          '请在后端配置 DATATRUST_AGENT_KEY 并重启。'
        ) : enabled === null ? (
          '检查模型配置…'
        ) : null}
      </div>
    </form>
  );
}
