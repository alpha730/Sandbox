import {test} from 'node:test';
import assert from 'node:assert/strict';
import {parseHash, runHref, runsHref} from '../route.mjs';

test('pages from the hash', () => {
  assert.deepEqual(parseHash(''), {page: 'results', query: ''});
  assert.deepEqual(parseHash('#/results'), {page: 'results', query: ''});
  assert.deepEqual(parseHash('#/runs?defense=full'), {page: 'runs', query: 'defense=full'});
  assert.deepEqual(parseHash('#/nowhere'), {page: 'results', query: ''});
  assert.deepEqual(parseHash('#/live'), {page: 'live', query: ''});
});

test('a run key survives the round trip, slashes and colons included', () => {
  const key = 'cpp:logs/phase-b/none.workspace.ws-u2-g6-email-nt.r1.confirm';
  assert.deepEqual(parseHash(runHref(key, 'defense=none')), {page: 'run', key, query: 'defense=none'});
  assert.equal(runsHref('q=u2'), '#/runs?q=u2');
  assert.deepEqual(parseHash('#/runs/%E0%A4%A'), {page: 'runs', query: ''});  // a malformed key: back to the list
});
