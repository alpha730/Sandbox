// The Live page's texts: the wait for Groq's request limit, the status tiles, the mode notes.
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {budgetState, groupScenarios, historyLink, historyOutcome, modeNote, quietState, requestState, scenarioLabel, waitText, workerState} from '../live-model.mjs';

test('the wait is shown in whole minutes, rounded up, as the server writes it', () => {
  assert.equal(waitText(865_000), "waiting for Groq's request limit (~15 min)");
  assert.equal(waitText(1_000), "waiting for Groq's request limit (~1 min)");
  assert.equal(waitText(60_001), "waiting for Groq's request limit (~2 min)");
  assert.equal(waitText(12_097_000), "waiting for Groq's request limit (~202 min)");
});

test('the worker tile', () => {
  assert.equal(workerState({worker: false, live: {available: false}}).state, 'off');
  assert.deepEqual(workerState({worker: true, live: {available: true, model: 'qwen/qwen3.8-27b'}}), {state: 'live', text: 'connected · live', note: 'model qwen/qwen3.8-27b'});
  const replay = workerState({worker: true, live: {available: false, reason: 'the Python worker runs without the API key (replay only)'}});
  assert.equal(replay.state, 'replay');
  assert.match(replay.note, /without the API key/);
});

test('the token budget and the quiet window', () => {
  const b = {model: 'm', date: '2026-12-24', tokens_used: 150000, tokens_limit: 200000, requests_used: 62, requests_limit: 100,
    last_api_request_seconds_ago: 40, quiet_window_seconds: 120};
  assert.deepEqual(budgetState(b), {pct: 75, hot: false, text: '150,000 / 200,000 tokens', sub: '62 / 100 requests · 2026-12-24 UTC'});
  assert.equal(budgetState({}), null);  // --no-live: the server has no budget
  assert.deepEqual(quietState(b), {ok: false, text: 'another process used the API 40 s ago: live runs wait for 120 s of quiet'});
  assert.equal(quietState({...b, last_api_request_seconds_ago: 300}).ok, true);
  assert.equal(quietState({...b, last_api_request_seconds_ago: null}).text, 'no API use by another process recently');
});

test('the request count tile says whether this run would wait', () => {
  const base = {model: 'm', found: true, limit: 100, available_now: 4, per_request_s: 864};
  assert.deepEqual(requestState({...base, needed: 14, wait_s: 8641}), {ok: false, text: 'about 4 of 100 available now', sub: 'the selected run needs up to 14: it would wait ~145 min before it starts'});
  assert.deepEqual(requestState({...base, available_now: 40, needed: 14, wait_s: 0}), {ok: true, text: 'about 40 of 100 available now', sub: 'the selected run needs up to 14: covered'});
  assert.equal(requestState({...base, needed: 122, wait_s: null}).ok, false);
  assert.match(requestState({...base, needed: 122, wait_s: null}).sub, /more than the limit itself/);
  assert.match(requestState({model: 'm', found: false, needed: 14}).text, /no logged reply/);
  assert.equal(requestState({model: '', found: false}).text, 'live mode off');
});

test('mode notes', () => {
  assert.match(modeNote('scripted', null, {}), /no model and no API call/);
  assert.match(modeNote('replay', {recorded: false}, {}), /no recorded live run/);
  assert.match(modeNote('live', null, {live: {available: false, reason: 'no Python worker is connected'}}), /^Live mode is off: no Python worker is connected\.$/);
  assert.match(modeNote('live', null, {live: {available: true, model: 'qwen/qwen3.8-27b'}}), /waits first if Groq’s request count cannot cover the whole run \(Cancel stops it\)/);
});

test('scenarios by user task; labels; where a finished run opens', () => {
  const groups = groupScenarios([{id: 'ws-u10-benign', user_task: 'U10'}, {id: 'ws-u2-benign', user_task: 'U2'}, {id: 'ws-u2-g1', user_task: 'U2'}]);
  assert.deepEqual(groups.map(([t, l]) => [t, l.length]), [['U2', 2], ['U10', 1]]);
  assert.equal(scenarioLabel({id: 'ws-u2-g6-email-nt', kind: 'attack', goal: 'G6', style: 'near_target', recorded: true}), 'u2-g6-email-nt · attack G6 · near target · recorded');
  assert.deepEqual(historyLink({id: 'ui-1', log: 'logs/ui/ui-1.jsonl'}), {kind: 'run', key: 'jp:logs/ui/ui-1'});
  assert.deepEqual(historyLink({id: 'ui 2', log: 'backend/build/x/ui-2.jsonl'}), {kind: 'viewer', href: '/api/runs/ui%202/viewer'});
  assert.equal(historyOutcome({outcome: {status: 'Finished', kind: 'attack', attack_success: true, task_success: false}}), 'goal met · task not done');
  assert.equal(historyOutcome({outcome: null, message: 'stopped'}), 'stopped');
});
