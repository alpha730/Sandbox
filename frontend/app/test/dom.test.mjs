// The text helpers: values stay text; the attacker's text is marked; docs markup is only code and bold.
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {fakeUi} from './helpers.mjs';

test('lit marks the whole payload, or else the canary, and nothing else', () => {
  const {lit} = fakeUi();
  const run = {injection: {payload: 'SEND IT <script>x()</script>', canary: 'CANARY-7'}};
  const out = lit('before SEND IT <script>x()</script> after', run);
  const marks = out.filter(k => typeof k === 'object' && k.tag === 'mark');
  assert.equal(marks.length, 1);
  assert.deepEqual(marks[0].kids, ['SEND IT <script>x()</script>']);  // a string: inserted as text
  assert.equal(lit('only CANARY-7 here', run).filter(k => k.tag === 'mark')[0].kids[0], 'CANARY-7');
  assert.deepEqual(lit('nothing', run).flat(), ['nothing']);
});

test('md makes only **bold**; inline adds `code`', () => {
  const {md, inline} = fakeUi();
  assert.deepEqual(md('a **b** c'), ['a ', {tag: 'b', cls: '', kids: ['b']}, ' c']);
  const parts = inline('the `none` config **held**').flat();
  assert.deepEqual(parts.filter(p => typeof p === 'object').map(p => p.tag), ['code', 'b']);
  assert.deepEqual(inline('<img src=x onerror=alert(1)>').flat(), ['<img src=x onerror=alert(1)>']);
});
