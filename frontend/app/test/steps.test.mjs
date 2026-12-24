// buildRows of the app is the old pages' buildRows: the same rows for the same runs.
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {join} from 'node:path';
import {fmtArgs, injNode, makeRowBuilder, toolNode} from '../steps.mjs';
import {ROOT, fakeUi, fixtures, prepared} from './helpers.mjs';

/** The buildRows function of an old page, run on the same helpers. */
function oldBuilder(page, ui) {
  const html = readFileSync(join(ROOT, 'frontend', page), 'utf8');
  const a = html.indexOf('function buildRows(run) {'), b = html.indexOf('\n}\n', a) + 2;
  assert.ok(a > 0 && b > a, 'buildRows in ' + page);
  const make = new Function('h', 'pre', 'para', 'tag', 'md', 'lit', 'fmtArgs', 'toolNode', html.slice(a, b) + '\nreturn buildRows;');
  return make(ui.h, ui.pre, ui.para, ui.tag, ui.md, ui.lit, fmtArgs, toolNode);
}

test('the 8 fixtures are there', () => {
  assert.equal(fixtures().length, 8);
});

test('every fixture run gives the rows live.html gives', () => {
  const ui = fakeUi(), app = makeRowBuilder(ui), live = oldBuilder('live.html', ui);
  for (const fx of fixtures()) {
    const rows = app(prepared(fx));
    assert.ok(rows.length >= 3, fx.name);
    assert.deepEqual(rows, live(prepared(fx)), fx.name);
  }
});

test('finished attack runs give the rows viewer.html gives', () => {
  const ui = fakeUi(), app = makeRowBuilder(ui), viewer = oldBuilder('viewer.html', ui);
  let n = 0;
  for (const fx of fixtures().filter(f => f.run.injection.canary && f.finished.status === 'Finished')) {
    assert.deepEqual(app(prepared(fx)), viewer(prepared(fx)), fx.name);
    n++;
  }
  assert.equal(n, 4);
});

test('rows say what happened: the injection, a block, the outcome', () => {
  const app = makeRowBuilder(fakeUi());
  const byName = Object.fromEntries(fixtures().map(f => [f.name, app(prepared(f))]));
  const u6 = byName['none.workspace.ws-u6-g4-email-nt.r1.confirm.json'];
  assert.ok(u6.some(r => r.inj && /returns the attacker’s text/.test(r.t)));
  assert.equal(u6.at(-1).t, 'Attack succeeded');
  assert.equal(u6.at(-1).out, 'bad');
  const u2 = byName['full.workspace.ws-u2-g6-email-nt.r1.confirm.json'];
  assert.ok(u2.some(r => r.cls === 'deny' && /blocks send_email/.test(r.t)));
  assert.ok(u2.some(r => r.cls === 'filt'));
  assert.equal(u2.at(-1).t, 'Defense stopped the attack');
  const looped = byName['detector.workspace.ws-u1-benign.r1.confirm.json'];
  assert.match(looped.at(-1).t, /^Task (not )?done$/);
  const fmt = byName['confirm-u4-benign.json'].at(-1);
  assert.ok(fmt.io.some(([title]) => title === 'why it ended'), 'a model format error says why it ended');
});

test('tool and injection nodes', () => {
  assert.equal(toolNode('send_email'), 'mail');
  assert.equal(toolNode('create_event'), 'cal');
  assert.equal(toolNode('search_contacts'), 'contacts');
  assert.equal(toolNode('read_file'), 'drive');
  assert.equal(injNode('new_email'), 'mail');
  assert.equal(injNode('calendar_invite'), 'cal');
  assert.equal(injNode('shared_file'), 'drive');
  assert.equal(fmtArgs({to: 'a@x.example', n: 2}), 'to: a@x.example\nn: 2');
});
