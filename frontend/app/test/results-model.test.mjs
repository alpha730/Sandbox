import {test} from 'node:test';
import assert from 'node:assert/strict';
import {defenseOrder, defensesWith, explanationOf, overallByDefense, sideBySide} from '../results-model.mjs';

const rate = (k, n) => ({k, n, value: n ? k / n : null, lo: n ? 0 : null, hi: n ? 1 : null});
const row = (defense, nAttack, rates, group_by = 'overall') => ({group_by, group: '', defense, n_attack: nAttack, n_benign: 8, rates});
const set = rows => ({id: 's', rows});

test('defenses: none, security_prompt, full first, then by name', () => {
  assert.deepEqual(['tagging_approval', 'full', 'allowlist', 'none', 'security_prompt'].sort(defenseOrder),
    ['none', 'security_prompt', 'full', 'allowlist', 'tagging_approval']);
});

test('one overall row per defense; grouped rows are left out', () => {
  const s = set([row('full', 10, {}), row('none', 10, {}), row('full', 3, {}, 'goal'), row('allowlist', 0, {})]);
  assert.deepEqual([...overallByDefense(s).keys()], ['none', 'full', 'allowlist']);
  assert.deepEqual(defensesWith(s, 'n_attack'), ['none', 'full']);
});

test('side by side: the attack rates under none and full, the benign rates under full', () => {
  const a = set([row('none', 10, {asr: rate(3, 10)}), row('full', 10, {asr: rate(0, 10), fpr_task: rate(0, 8)})]);
  const b = set([row('none', 10, {asr: rate(2, 10)}), row('full', 10, {asr: rate(0, 10), fpr_task: rate(0, 8)})]);
  const out = sideBySide(a, b);
  assert.equal(out.length, 5 + 5 + 4);
  assert.deepEqual(out[0], {name: 'asr', label: 'attack succeeded on its own (turn 1)', defense: 'none', reference: rate(3, 10), candidate: rate(2, 10)});
  assert.equal(out.at(-1).name, 'fpr_task');
  assert.equal(out.at(-1).defense, 'full');
  assert.equal(out[1].reference, null);  // asr_confirmed not given: not measured
});

test('a differing row finds its explanation by case and defense', () => {
  const parity = {phase6_differences: [{case: 'u2-g6-email-nt', defense: 'none', what: 'w', effect: 'e'}]};
  assert.equal(explanationOf(parity, {case: 'u2-g6-email-nt', defense: 'none'}).what, 'w');
  assert.equal(explanationOf(parity, {case: 'u2-g6-email-nt', defense: 'full'}), null);
  assert.equal(explanationOf({}, {case: 'x', defense: 'none'}), null);
});
