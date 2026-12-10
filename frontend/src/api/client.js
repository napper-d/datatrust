const JSON_HEADERS = { Accept: 'application/json' };

async function request(path, options = {}) {
  const response = await fetch(path, {
    headers: JSON_HEADERS,
    ...options
  });
  if (!response.ok) {
    const text = await response.text();
    throw new Error(`${response.status} ${response.statusText}: ${text}`);
  }
  return response.json();
}

export function getHealth() {
  return request('/actuator/health');
}

export function getApiInfo() {
  return request('/api');
}

export function listRuns() {
  return request('/api/runs');
}

export function getRun(runId) {
  return request(`/api/runs/${runId}`);
}

export function getRunDiff(runId) {
  return request(`/api/runs/${runId}/diff`);
}

export function listIssues() {
  return request('/api/issues');
}
