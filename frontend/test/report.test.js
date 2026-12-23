import test from 'node:test';
import assert from 'node:assert/strict';
import { buildGroups, caseStatus, duration, verdict } from '../src/report/model.js';
import { getCaseRows, CASE_ROWS_LIMIT } from '../src/api/client.js';
import { toRun, toCaseCatalog, toAssertions, toDiffs } from '../src/data/adapters.js';

const engines = ['postgres', 'hive'];
const cases = toCaseCatalog([
  { queryId: 'Q1', engines },
  { queryId: 'Q2', engines: ['postgres'] }
]);
const pg = { engine: 'postgres', caseId: 'Q1', status: 'PASS', elapsedMs: 0 };
const hive = { engine: 'hive', caseId: 'Q1', status: 'PASS', elapsedMs: 7 };
const run = toRun({
  id: 8,
  suiteId: 4,
  status: 'SUCCESS',
  passed: 3,
  passedCases: 2,
  totalCases: 2,
  startedAt: '2026-01-01T01:00:00Z',
  finishedAt: '2026-01-01T01:00:02.560Z'
});

test('pending, skipped and missing results do not count as a fully passed case', () => {
  assert.equal(caseStatus(cases[0], [pg]), 'PENDING');
  assert.equal(toAssertions([pg], [], cases, [])[0].result, 'PENDING');
  for (const status of ['SKIPPED', 'PASS', 'FAIL', 'ERROR']) {
    assert.equal(caseStatus(cases[0], [pg, { ...hive, status }]), status);
  }
});
test('database summaries include pending queries, without charging them any time', () => {
  const [p, h] = buildGroups(engines, [pg], cases);
  assert.deepEqual([p.pass, p.total, p.avg, h.pass, h.total, h.avg], [1, 2, 0, 0, 1, null]);
  const [group] = buildGroups(engines, [pg, { ...pg, caseId: 'Q2', elapsedMs: 8 }], cases);
  assert.equal(group.avg, 4);
  assert.equal(group.sum, 8);
});
test('reports distinguish completion from acceptance and count failed queries separately', () => {
  const pass = { status: 'PASS' };
  assert.equal(verdict(run, pass).title, '所有测试均已通过');
  assert.equal(verdict(run, { status: 'BLOCK' }).error, true);
  assert.equal(verdict(run, { status: 'PENDING' }).waiting, true);
  assert.equal(verdict({ ...run, status: 'RUNNING' }, pass).waiting, true);
  assert.equal(verdict(run, pass, [{ status: 'WARN' }]).waiting, true);
  assert.equal(verdict({ ...run, failed: 1, error: 1 }, pass).error, true);
});
test('duration uses full timestamps and keeps unfinished runs distinct from zero', () => {
  assert.equal(run.suiteId, 4);
  assert.equal(duration(run), 2.56);
  assert.equal(duration({ ...run, finishedAt: null }), null);
  assert.equal(duration({ ...run, finishedAt: run.startTime }), 0);
});
test('difference samples preserve missing rows and non-numeric fields', () => {
  const sample = {
    caseId: 'Q1',
    diff: { summary: { missing: 1 }, rows: [{ key: 'abc', hive: null, postgres: { title: '标题' } }] }
  };
  assert.deepEqual(toDiffs([sample, { diff: { rows: [] } }]), [sample]);
});
test('actual and reference requests include run, source, page, and cancellation signal', async (t) => {
  const signal = new AbortController().signal;
  const fetchMock = t.mock.method(globalThis, 'fetch', async () => new Response('[]'));
  for (const source of ['hive', 'golden']) {
    await getCaseRows(8, 'Q 1', source, 500, signal);
    const [url, options] = fetchMock.mock.calls.at(-1).arguments;
    assert.equal(
      url,
      '/api/runs/8/cases/Q%201/rows?source=' + source + '&offset=500&limit=' + CASE_ROWS_LIMIT
    );
    assert.equal(options.signal, signal);
  }
});
