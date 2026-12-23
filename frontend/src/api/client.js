const JSON_HEADERS = { Accept: 'application/json' };

function parseBody(text) {
  if (!text) return null;
  try {
    return JSON.parse(text);
  } catch {
    return text;
  }
}

async function request(path, options = {}) {
  const hasBody = options.body != null;
  const response = await fetch(path, {
    ...options,
    headers: {
      ...JSON_HEADERS,
      ...(hasBody ? { 'Content-Type': 'application/json' } : {}),
      ...(options.headers ?? {})
    }
  });
  const data = parseBody(await response.text());
  if (!response.ok) {
    const error = new Error(
      (data && data.message) || `${response.status} ${response.statusText}`
    );
    error.status = response.status;
    error.code = data?.code;
    error.details = data?.details;
    throw error;
  }
  return data;
}

// ---- 平台自身 ----
export function getHealth() {
  return request('/actuator/health');
}

export function getApiInfo() {
  return request('/api');
}

// ---- 契约包 ----
const draftPath = '/api/packs/movie-dw/query-draft';

export function getDraftStatus() {
  return request(draftPath);
}

export async function downloadQueryDraft(input) {
  const response = await fetch(draftPath, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(input)
  });
  if (!response.ok || !response.headers.get('Content-Type')?.startsWith('application/zip')) {
    const error = parseBody(await response.text());
    throw new Error(error?.message || '草稿生成失败，请稍后重试。');
  }
  return response.blob();
}

export function listPacks() {
  return request('/api/packs');
}

export function getPackBootstrap(packId) {
  return request(`/api/packs/${encodeURIComponent(packId)}/bootstrap`);
}

export function startPackBootstrap(packId, body) {
  return request(`/api/packs/${encodeURIComponent(packId)}/bootstrap`, {
    method: 'POST',
    body: JSON.stringify(body ?? {})
  });
}

export function getBootstrapJob(packId, jobId) {
  return request(
    `/api/packs/${encodeURIComponent(packId)}/bootstrap/jobs/${encodeURIComponent(jobId)}`
  );
}

// ---- 本机桌面动作（后端弹原生对话框 / 打开目录） ----
export function chooseDirectory(body) {
  return request('/api/system/choose-directory', {
    method: 'POST',
    body: JSON.stringify(body ?? {})
  });
}

export function chooseFile(body) {
  return request('/api/system/choose-file', {
    method: 'POST',
    body: JSON.stringify(body ?? {})
  });
}

export function openDirectory(path) {
  return request('/api/system/open-directory', {
    method: 'POST',
    body: JSON.stringify({ path })
  });
}

// ---- 套件 ----
export function listSuites() {
  return request('/api/suites');
}

export function importSuite(packId) {
  const query = packId ? `?packId=${encodeURIComponent(packId)}` : '';
  return request(`/api/suites/import${query}`, { method: 'POST' });
}

export function listSuiteCases(suiteId) {
  return request(`/api/suites/${suiteId}/cases`);
}

// ---- 运行 ----
export function listRuns(limit = 20) {
  return request(`/api/runs?limit=${limit}`);
}

export function createRun(body) {
  return request('/api/runs', { method: 'POST', body: JSON.stringify(body ?? {}) });
}

export function getRun(runId) {
  return request(`/api/runs/${runId}`);
}

export function getRunResults(runId) {
  return request(`/api/runs/${runId}/results`);
}

export const CASE_ROWS_LIMIT = 500;

export function getCaseRows(runId, caseId, source, offset, signal) {
  const query = new URLSearchParams({ source, offset, limit: CASE_ROWS_LIMIT });
  return request(`/api/runs/${runId}/cases/${encodeURIComponent(caseId)}/rows?${query}`, { signal });
}

export function getRunDiff(runId) {
  return request(`/api/runs/${runId}/diff`);
}

export function getRunAssertions(runId) {
  return request(`/api/runs/${runId}/assertions`);
}

export function cancelRun(runId) {
  return request(`/api/runs/${runId}/cancel`, { method: 'POST' });
}

// ---- 问题 ----
export function listIssues() {
  return request('/api/issues');
}

export function createIssue(body) {
  return request('/api/issues', { method: 'POST', body: JSON.stringify(body) });
}

export function getIssue(issueId) {
  return request(`/api/issues/${issueId}`);
}

export function getIssueEvents(issueId) {
  return request(`/api/issues/${issueId}/events`);
}

export function patchIssue(issueId, body) {
  return request(`/api/issues/${issueId}`, { method: 'PATCH', body: JSON.stringify(body) });
}

// ---- 血缘 / 覆盖 ----
export function getLineageCoverage(suiteId) {
  return request(`/api/lineage/coverage/${suiteId}`);
}

export function getLineageImpact(nodeKey, maxDepth = 6) {
  return request(`/api/lineage/${encodeURIComponent(nodeKey)}/impact?maxDepth=${maxDepth}`);
}

export function getLineageMermaid(suiteId) {
  // 端点返回 text/plain；不能带默认的 Accept: application/json，否则 Spring 报 406/500。
  return request(`/api/lineage/mermaid/${suiteId}`, {
    headers: { Accept: 'text/plain' }
  });
}

// ---- 报告导出（A2：单次运行 JSON / Markdown） ----
export async function exportReport(runId, format = 'json') {
  const response = await fetch(`/api/reports/${runId}?format=${encodeURIComponent(format)}`, {
    headers: { Accept: format === 'md' ? 'text/markdown' : 'application/json' }
  });
  if (!response.ok) {
    const data = parseBody(await response.text());
    const error = new Error(
      (data && data.message) || `${response.status} ${response.statusText}`
    );
    error.status = response.status;
    error.code = data?.code;
    error.details = data?.details;
    throw error;
  }
  const content = await response.text();
  const disposition = response.headers.get('Content-Disposition') ?? '';
  const match = /filename="?([^";]+)"?/i.exec(disposition);
  const filename = match?.[1] ?? `datatrust-run-${runId}.${format}`;
  const blob = new Blob([content], {
    type: format === 'md' ? 'text/markdown;charset=utf-8' : 'application/json;charset=utf-8'
  });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = filename;
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
  return { filename, content };
}

// ---- Gate ----
export function getGate(runId) {
  return request(`/api/gates/${runId}`);
}

export function evaluateGate(runId) {
  return request('/api/gates/evaluate', { method: 'POST', body: JSON.stringify({ runId }) });
}
