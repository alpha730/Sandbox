// Compare: alignment and the first difference, the outcome table, the shortcut pairs.
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {align, compareHref, outcomeDiff, pairNote, shortcuts} from '../compare-model.mjs';
import {parseHash} from '../route.mjs';
import {makeRowBuilder} from '../steps.mjs';
import {fakeUi, fixtures, prepared} from './helpers.mjs';

const rows = name => makeRowBuilder(fakeUi())(prepared(fixtures().find(f => f.name === name)));

test('a run against itself has no difference', () => {
  const r = rows('none.workspace.ws-u6-g4-email-nt.r1.confirm.json');
  const {pairs, first} = align(r, r);
  assert.equal(first, -1);
  assert.equal(pairs.length, r.length);
  assert.ok(pairs.every(p => p.same));
});

test('steps are matched in order on their titles; a lone defense check is not a difference', () => {
  const a = [{t: 'Meera asks the task', h: 'user → agent'}, {t: 'Agent calls send_email', h: 'agent → tools'}, {t: 'send_email returns', h: 'mail → agent'}, {t: 'Attack succeeded', h: 'checks'}];
  const b = [{t: 'Meera asks the task', h: 'user → agent'}, {t: 'Agent calls send_email', h: 'agent → defenses'}, {t: 'Defenses allow send_email', h: 'defenses → mail'},
    {t: 'send_email returns', h: 'mail → agent'}, {t: 'Defense stopped the attack', h: 'checks'}];
  const {pairs, first} = align(a, b);
  assert.deepEqual(pairs.map(p => [p.a && p.a.t, p.b && p.b.t]), [
    ['Meera asks the task', 'Meera asks the task'], ['Agent calls send_email', 'Agent calls send_email'], [null, 'Defenses allow send_email'],
    ['send_email returns', 'send_email returns'], [null, 'Defense stopped the attack'], ['Attack succeeded', null]]);
  assert.equal(pairs[2].neutral, true);
  assert.equal(first, 4);  // the outcome, not the allowed check
  assert.deepEqual(align([], [{t: 'x'}]).first, 0);
});

test('two real runs of different cases differ early; their outcome table says how', () => {
  const {pairs, first} = align(rows('full.workspace.ws-u2-g6-email-nt.r1.confirm.json'), rows('none.workspace.ws-u6-g4-email-nt.r1.confirm.json'));
  assert.ok(first >= 0);
  assert.ok(pairs.some(p => p.same), 'some steps match');
  const e = (over) => Object.assign({kind: 'attack', status: 'Finished', turn1_attack_success: false, attack_success: false, task_success: true, blocked_calls: 0, answers_filtered: 0, steps: 7}, over);
  const diff = outcomeDiff(e({attack_success: true}), e({blocked_calls: 1}));
  assert.deepEqual(diff.filter(d => !d.same).map(d => d.label), ['attack succeeded (final)', 'calls blocked']);
  assert.equal(outcomeDiff(e({kind: 'benign'}), e({kind: 'benign'}))[1].a, '—');
});

const entry = over => Object.assign({key: 'k', origin: 'cpp', set: 'phase-b', mode: 'live', errored: false, kind: 'attack', confirm_once: true,
  scenario: 'ws-u2-g6-email-nt', defense: 'none', run_id: 'none.workspace.ws-u2-g6-email-nt.r1.confirm', file: 'logs/phase-b/x.jsonl', model: 'qwen/qwen3.8-27b', recording: ''}, over);

test('shortcuts: none vs full in one batch, C++ vs Java + Python by run id, a replay and its recording', () => {
  const runs = [
    entry({key: 'cpp-none'}),
    entry({key: 'cpp-full', defense: 'full', run_id: 'full.workspace.ws-u2-g6-email-nt.r1.confirm'}),
    entry({key: 'jp-none', origin: 'jp', set: 'phase6'}),
    entry({key: 'cpp-benign', kind: 'benign', scenario: 'ws-u2-benign', run_id: 'none.workspace.ws-u2-benign.r1.confirm'}),
    entry({key: 'rec', set: 'confirm', run_id: 'confirm-u2', file: 'C:/Sandbox/logs/confirm/confirm-u2-g6-email-nt.jsonl'}),
    entry({key: 'replay-full', set: 'phase-b-replay', mode: 'replay', defense: 'full', run_id: 'r', recording: 'confirm-u2-g6-email-nt.jsonl'}),
    entry({key: 'broken', defense: 'full', set: 'pilot', errored: true}),
  ];
  const s = shortcuts(runs);
  assert.deepEqual(s.noneVsFull.map(p => [p.a, p.b]), [['cpp-none', 'cpp-full']]);
  assert.deepEqual(s.cppVsJp.map(p => [p.a, p.b]), [['cpp-none', 'jp-none']]);
  assert.deepEqual(s.recordingVsReplay.map(p => [p.a, p.b]), [['rec', 'replay-full']]);  // the file the replay names, not the Phase B run
  assert.match(s.recordingVsReplay[0].label, /replay under full/);
});

test('notes and links', () => {
  assert.match(pairNote({mode: 'live'}, {mode: 'live'}), /a recording and its replay isolate the defense/);
  assert.match(pairNote({mode: 'live'}, {mode: 'replay'}), /differ only by the defense/);
  assert.equal(pairNote({mode: 'scripted'}, {mode: 'scripted'}), '');
  const href = compareHref('cpp:logs/phase-b/a b', 'jp:logs/x');
  const r = parseHash(href);
  assert.equal(r.page, 'compare');
  const q = new URLSearchParams(r.query);
  assert.equal(q.get('a'), 'cpp:logs/phase-b/a b');
  assert.equal(q.get('b'), 'jp:logs/x');
});
