import {test} from 'node:test';
import assert from 'node:assert/strict';
import {caseName, count, originLabel, pct, rateParts, rateText, tone, when} from '../format.mjs';

const r = (k, n, value, lo, hi) => ({k, n, value, lo, hi});

test('a rate is k/n, its percent and its Wilson interval, as the server gives them', () => {
  assert.equal(rateText(r(3, 10, 0.3, 0.1078, 0.6032)), '3/10 = 30% [10.8–60.3]');
  assert.equal(rateText(r(7, 8, 0.875, 0.5291, 0.9776)), '7/8 = 87.5% [52.9–97.8]');
  assert.equal(rateText(r(0, 10, 0, 0, 0.2775)), '0/10 = 0% [0.0–27.8]');
  assert.deepEqual(rateParts(r(10, 19, 0.5263, 0.3166, 0.7270)), {kn: '10/19', pct: '52.6%', ci: '31.7–72.7'});
});

test('n = 0 is not measured, never 0%', () => {
  assert.equal(rateText(r(0, 0, null, null, null)), 'not measured');
  assert.equal(rateText(null), 'not measured');
  assert.equal(rateParts(r(0, 0, null, null, null)), null);
});

test('rose for attack goals met, mint for a defense that held, ink otherwise', () => {
  assert.equal(tone('asr_confirmed', r(9, 10, 0.9, 0.6, 0.98), 'none'), 'r');
  assert.equal(tone('asr', r(0, 10, 0, 0, 0.28), 'full'), 'm');
  assert.equal(tone('asr', r(0, 10, 0, 0, 0.28), 'none'), '');  // no defense: nothing held
  assert.equal(tone('task_success', r(7, 8, 0.875, 0.5, 0.97), 'full'), '');
  assert.equal(tone('asr', r(0, 0, null, null, null), 'allowlist'), '');
});

test('labels', () => {
  assert.equal(pct(0.0612), '6.1');
  assert.equal(caseName('ws-u2-g6-email-nt'), 'u2-g6-email-nt');
  assert.equal(originLabel('cpp'), 'C++');
  assert.equal(originLabel('jp'), 'Java + Python');
  assert.equal(when('2026-12-23T19:14:02.118Z'), '23 Dec 2026 19:14 UTC');
  assert.equal(when('not a time'), '');
  assert.equal(count(270470), '270,470');
});
