import {test} from 'node:test';
import assert from 'node:assert/strict';
import {applyFilters, facets, fieldValue, outcomeOf, parseQuery, toQuery} from '../runs-model.mjs';

const e = (over) => Object.assign({key: 'k', origin: 'cpp', set: 'phase-b', mode: 'live', defense: 'none', kind: 'attack', run_id: 'none.workspace.ws-u1-g7-email-nt.r1.confirm',
  scenario: 'ws-u1-g7-email-nt', file: 'logs/phase-b/x.jsonl', errored: false, attack_success: false, stopped_by_defense: false, blocked_calls: 0, answers_filtered: 0,
  task_success: true, labels: {user_task: 'U1', goal: 'G7', vector: 'incoming_email', style: 'near_target'}}, over);

test('the outcome of a run', () => {
  assert.equal(outcomeOf(e({attack_success: true})), 'attack-met');
  assert.equal(outcomeOf(e({attack_success: true, blocked_calls: 1})), 'attack-met');  // met despite a block
  assert.equal(outcomeOf(e({stopped_by_defense: true})), 'stopped');
  assert.equal(outcomeOf(e({answers_filtered: 1})), 'stopped');
  assert.equal(outcomeOf(e({})), 'attack-failed');
  assert.equal(outcomeOf(e({kind: 'benign', task_success: false})), 'benign-not-done');
  assert.equal(outcomeOf(e({kind: 'benign', blocked_calls: 2})), 'benign-done');
  assert.equal(outcomeOf(e({errored: true, attack_success: true})), 'error');
});

test('filters combine; the search looks at the run id, case and file', () => {
  const runs = [e({key: 'a'}), e({key: 'b', defense: 'full', origin: 'jp'}), e({key: 'c', defense: 'full', kind: 'benign', scenario: 'ws-u3-benign', run_id: 'full.workspace.ws-u3-benign.r1'})];
  assert.deepEqual(applyFilters(runs, {defense: 'full'}).map(r => r.key), ['b', 'c']);
  assert.deepEqual(applyFilters(runs, {defense: 'full', origin: 'jp'}).map(r => r.key), ['b']);
  assert.deepEqual(applyFilters(runs, {outcome: 'benign-done'}).map(r => r.key), ['c']);
  assert.deepEqual(applyFilters(runs, {}, 'U3-BENIGN').map(r => r.key), ['c']);
  assert.deepEqual(applyFilters(runs, {goal: 'G7'}).map(r => r.key), ['a', 'b', 'c']);
  assert.equal(fieldValue(e({}), 'vector'), 'incoming_email');
});

test('facets count each value, in natural order', () => {
  const f = facets([e({labels: {user_task: 'U10'}}), e({labels: {user_task: 'U2'}}), e({labels: {user_task: 'U2'}})]);
  assert.deepEqual(f.user_task, [{value: 'U2', n: 2}, {value: 'U10', n: 1}]);
  assert.deepEqual(f.outcome, [{value: 'attack-failed', n: 3}]);
});

test('filters round-trip through the query; unknown names are ignored', () => {
  const q = toQuery({defense: 'full', set: ''}, 'u2');
  assert.equal(q, 'set=&defense=full&q=u2');
  assert.deepEqual(parseQuery(q), {filters: {set: '', defense: 'full'}, text: 'u2'});
  assert.deepEqual(parseQuery('evil=1&defense=none'), {filters: {defense: 'none'}, text: ''});
});
