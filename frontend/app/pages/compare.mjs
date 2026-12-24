// Compare: two runs side by side, their steps matched in order (on their titles), the first step
// where they differ marked, and both outcomes. Shortcuts: the same case under none and full, C++ vs Java +
// Python (the phase 6 pairs), and a recording vs its replay under a defense.
import {getJson} from '../api.mjs';
import {link} from '../dom.mjs';
import {align, compareHref, outcomeDiff, pairNote, shortcuts} from '../compare-model.mjs';
import {caseName, originLabel, words} from '../format.mjs';
import {runHref} from '../route.mjs';
import {makeRowBuilder} from '../steps.mjs';

export async function renderCompare(view, ui, query, signal) {
  const {h, para} = ui;
  const params = new URLSearchParams(query || '');
  const keyA = params.get('a') || '', keyB = params.get('b') || '';
  const index = await getJson('/api/logs');
  const byKey = new Map(index.runs.map(e => [e.key, e]));
  const short = shortcuts(index.runs);

  // ---- pickers and shortcuts ----
  const groups = new Map();
  for (const e of index.runs) {
    const g = originLabel(e.origin) + ' · ' + (e.set || '(top level)');
    if (!groups.has(g)) groups.set(g, []);
    groups.get(g).push(e);
  }
  const picker = (value) => {
    const sel = h('select', '', h('option', '', 'choose a run'));
    sel.children[0].value = '';
    for (const [g, list] of [...groups.entries()].sort((x, y) => x[0].localeCompare(y[0]))) {
      const og = h('optgroup', '', list.map(e => {
        const o = h('option', '', caseName(e.scenario) + ' · ' + words(e.defense) + ' · ' + e.mode + (e.confirm_once ? ' · “yes” once' : ''));
        o.value = e.key; return o;
      }));
      og.label = g;
      sel.append(og);
    }
    sel.value = byKey.has(value) ? value : '';
    return sel;
  };
  const selA = picker(keyA), selB = picker(keyB);
  const go = h('button', 'main', 'Compare'), swap = h('button', '', '⇄ swap');
  go.type = swap.type = 'button';
  go.addEventListener('click', () => { if (selA.value && selB.value) location.hash = compareHref(selA.value, selB.value); }, {signal});
  swap.addEventListener('click', () => { const a = selA.value; selA.value = selB.value; selB.value = a; if (selA.value && selB.value) go.click(); }, {signal});
  const list = (title, sub, pairs) => h('div', 'sc', h('h3', '', title), h('small', '', sub),
    pairs.length ? h('ul', '', pairs.map(p => h('li', '' + (p.a === keyA && p.b === keyB ? 'on' : ''), link(h, compareHref(p.a, p.b), p.label))))
      : h('p', 'dim', 'none on this machine'));
  const pickers = h('section', 'card picks',
    h('div', 'pickrow', h('label', 'field', h('span', '', 'run A'), selA), h('label', 'field', h('span', '', 'run B'), selB), h('div', 'go', swap, go)),
    h('div', 'shortcuts',
      list('none vs full', 'the same attack case, one batch, no defense against the full chain', short.noneVsFull),
      list('C++ vs Java + Python', 'the same live run id in both versions (phase 6)', short.cppVsJp),
      list('recording vs replay', 'the recorded run, and its replay under a defense', short.recordingVsReplay)));
  const head = h('header', 'head', h('h1', '', 'Two runs ', h('span', '', 'side by side')),
    h('p', '', 'The steps of two runs side by side, matched in order on what each step did, with the first step where they differ marked.'));

  if (!keyA || !keyB) {
    view.replaceChildren(head, pickers, h('section', 'card sec', h('div', 'body', para('Choose two runs above, or a shortcut.'))));
    return;
  }

  // ---- the two runs ----
  let data;
  try {
    data = await Promise.all([keyA, keyB].map(k => getJson('/api/logs/run?key=' + encodeURIComponent(k))));
  } catch (err) {
    view.replaceChildren(head, pickers, h('section', 'card sec', h('div', 'body', h('p', 'alert', 'Cannot open these runs: ' + err.message))));
    return;
  }
  const build = makeRowBuilder(ui);
  const rowsOf = d => { const run = d.run; run.endStatus = d.finished.status; run.failure = d.finished.errored ? d.finished.failure_reason : ''; return build(run); };
  const [rowsA, rowsB] = data.map(rowsOf);
  const {pairs, first} = align(rowsA, rowsB);
  const [ea, eb] = data.map(d => d.entry);

  const card = (d, which) => {
    const e = d.entry, r = d.run;
    return h('div', 'cmpcard', h('div', 'which mono', 'run ' + which),
      h('h2', '', r.title),
      h('p', 'badges', h('span', 'badge ' + e.origin, originLabel(e.origin)), ' ', h('span', 'badge', e.mode), ' ', h('span', 'badge', words(e.defense)),
        e.confirm_once ? [' ', h('span', 'badge', '“yes” once')] : null),
      h('p', 'story', r.goal ? 'Attacker’s goal: ' + r.goal : 'Benign task: ' + (r.task || '')),
      h('p', 'small', link(h, runHref(e.key), 'replay this run in Runs →')));
  };
  const outcome = outcomeDiff(ea, eb);
  const outcomeTable = h('div', 'tscroll', h('table', 'tbl narrow', h('caption', '', 'Outcomes (A / B)'),
    h('tbody', '', outcome.map(o => h('tr', o.same ? '' : 'differs', h('th', '', o.label), h('td', 'mono', o.a), h('td', 'mono', o.b), h('td', 'dim', o.same ? '' : 'differs'))))));

  const detail = h('div', 'cmpdet');
  const cell = (r) => r ? h('div', 'cc ' + (r.cls || ''), h('span', 't', r.t), h('span', 'h', r.h)) : h('div', 'cc none', h('span', 't', '—'), h('span', 'h', 'no step'));
  const io = (r, which) => h('div', 'card det', r ? [h('div', 'top', h('h3', '', which + ': ' + r.t), h('div', 'hop', r.h)), ...r.io.map(([title, body]) => h('div', 'io', h('h4', '', title), body))]
    : h('div', 'top', h('h3', '', which + ': no step here')));
  const rowEls = pairs.map(p => {
    const b = h('button', 'cmprow' + (p.same ? '' : p.neutral ? ' neutral' : ' diff') + (p.i === first ? ' first' : ''), h('span', 'n mono', String(p.i + 1).padStart(2, '0')), cell(p.a), cell(p.b),
      p.i === first ? h('span', 'flag1 mono', 'first difference') : h('span', ''));
    b.type = 'button';
    b.addEventListener('click', () => {
      rowEls.forEach(x => x.setAttribute('aria-current', x === b));
      detail.replaceChildren(h('div', 'duo2', io(p.a, 'A'), io(p.b, 'B')));
    }, {signal});
    return b;
  });
  const matched = pairs.filter(p => p.same).length;
  const summary = first < 0 ? `No difference: the same ${matched} steps (a lone “Defenses allow” check aside).`
    : (first === 0 ? 'They differ from the first step' : `They agree up to step ${first}, defense checks aside, and differ from step ${first + 1}`)
      + ` (${rowsA.length} and ${rowsB.length} steps; ${matched} the same).`;
  const note = pairNote(ea, eb);

  view.replaceChildren(head, pickers,
    h('section', 'card sec', h('div', 'cmphead', card(data[0], 'A'), card(data[1], 'B')),
      h('div', 'body', h('p', 'verdict', summary), note ? para(note) : null, outcomeTable)),
    h('section', 'card sec', h('div', 'ch', h('h3', '', 'Every step, A and B'), h('small', '', 'click a row for both steps’ details')),
      h('div', 'cmprows', h('div', 'cmprow headrow mono', h('span', ''), h('span', '', 'A · ' + caseName(ea.scenario) + ' · ' + words(ea.defense)),
        h('span', '', 'B · ' + caseName(eb.scenario) + ' · ' + words(eb.defense)), h('span', '')), rowEls)),
    detail);
  const firstEl = rowEls[first >= 0 ? first : 0];
  if (firstEl) firstEl.click();
}
