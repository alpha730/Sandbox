// What the strict Content-Security-Policy needs, and what keeps log values from becoming markup:
// no inline script or style in the page, no inline event handlers, no eval, innerHTML only for the
// diagram's own icon constants; every module import resolves to a file of the app.
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {existsSync, readFileSync, readdirSync} from 'node:fs';
import {dirname, join, relative} from 'node:path';
import {pathToFileURL} from 'node:url';
import {APP} from './helpers.mjs';

const files = (dir = APP) => readdirSync(dir, {withFileTypes: true}).flatMap(d => d.isDirectory() ? (d.name === 'test' ? [] : files(join(dir, d.name))) : [join(dir, d.name)]);
const modules = () => files().filter(f => f.endsWith('.mjs'));

test('index.html has no inline script, style or handler and says Java + Python', () => {
  const html = readFileSync(join(APP, 'index.html'), 'utf8');
  assert.equal([...html.matchAll(/<script\b[^>]*>/g)].length, 1);
  assert.match(html, /<script type="module" src="\/app\/main\.mjs"><\/script>/);
  assert.doesNotMatch(html, /<style\b/);
  assert.doesNotMatch(html, /\sstyle=/);
  assert.doesNotMatch(html, /\son[a-z]+=/i);
  assert.match(html, /<footer class="foot">Java \+ Python/);
  assert.doesNotMatch(html, /fonts\.googleapis/);  // added by main.mjs: an outside stylesheet here would hold the scripts back
});

test('no eval, no string-built functions, innerHTML only for the icon constants', () => {
  for (const f of modules()) {
    const src = readFileSync(f, 'utf8'), name = relative(APP, f);
    assert.doesNotMatch(src, /\beval\(|new Function\(|insertAdjacentHTML|outerHTML|document\.write/, name);
    const uses = [...src.matchAll(/\.innerHTML\s*=\s*([^;]+);/g)].map(m => m[1].trim());
    assert.deepEqual(uses, name === 'diagram.mjs' ? ['ICON[n.icon]'] : [], name);
    assert.doesNotMatch(src, /setAttribute\(\s*['"](style|on[a-z]+)['"]/, name);
  }
});

test('every import resolves to a file of the app', () => {
  for (const f of modules()) {
    for (const m of readFileSync(f, 'utf8').matchAll(/from '(\.[^']+)'/g)) assert.ok(existsSync(join(dirname(f), m[1])), relative(APP, f) + ' imports ' + m[1]);
  }
});

test('every module parses (node --check), the pages that need a browser included', () => {
  for (const f of modules()) execFileSync(process.execPath, ['--check', f], {stdio: 'pipe'});
  assert.ok(modules().length >= 12);
});

test('every module but main.mjs links: its imports name exports that exist (as the browser checks)', async () => {
  for (const f of modules().filter(f => !f.endsWith('main.mjs'))) await import(pathToFileURL(f).href);
});
