import {toRun, toGate, toTrend} from '../src/data/adapters.js';
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readDialogue} from '../src/api/dialogue.js';

function stream(events, size = 1) {
  const data = new TextEncoder().encode(events.map(e => JSON.stringify(e) + '\n').join(''));
  return new ReadableStream({
    start(controller) {
      for (let i=0; i<data.length; i+=size) controller.enqueue(data.slice(i, i+size));
      controller.close();
    }
  });
}

test('progress and Chinese text survive arbitrary chunk boundaries', async () => {
  const events = [{type:'step',data:'查看结构'}, {type:'delta',data:'数\n据'}, {type:'reply',data:{text:'数\n据'}}];
  for (const size of [1,7,1024]) {
    const seen = [];
    const reply = await readDialogue(stream(events, size), (type,data) => seen.push({type,data}));
    assert.deepEqual(seen, events.slice(0,2));
    assert.deepEqual(reply,events[2].data);
  }
});

test('an interrupted or rejected stream never returns an executable plan', async () => {
  await assert.rejects(readDialogue(stream([{type:'step',data:'开始'}]), () => {}), /中断/);
  await assert.rejects(readDialogue(stream([{type:'error',data:'连接不可用'}]), () => {}), /连接不可用/);
});

test('formal rates use engine results, not the smaller number of cases', () => {
  const run = toRun({id: 1, suiteName: 'movie-dw', status:'SUCCESS', totalCases: 17, passed:33, gate:'PASS'});
  assert.equal(toTrend([run])[0].rate,100);
  assert.equal(run.cases,17);
});

test('a focused retest is labeled separately and cannot imply a pending gate', () => {
  const run = toRun({id: 2, suiteName:'movie-dw', status:'SUCCESS', totalCases:1, passed:3, focusedCase:'B05'});
  assert.equal(run.suite,'movie-dw / B05');
  assert.equal(toGate(null, run).label,'不适用');
});
