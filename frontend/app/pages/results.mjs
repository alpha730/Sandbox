// Results: the before/after defense results with Wilson intervals, Phase A, the replay, C++ vs
// Java + Python (phase 6) and the parity evidence. Every number is the server's (the committed
// CSVs); a rate with n = 0 says "not measured".
import {getJson} from '../api.mjs';
import {link} from '../dom.mjs';
import {count, originLabel, rateParts, tone, words} from '../format.mjs';
import {ATTACK_RATES, BENIGN_RATES, PHASE_A_RATES, REPLAY_RATES, defensesWith, explanationOf, findSet, overallByDefense, sideBySide} from '../results-model.mjs';
import {runHref} from '../route.mjs';
import {compareHref} from '../compare-model.mjs';

const REPO = 'https://github.com/alpha730/Sandbox/blob/main/';

export async function renderResults(view, ui) {
  const {h, para, inline} = ui;
  const [results, comparison, parity, logs] = await Promise.all([
    getJson('/api/results', true), getJson('/api/comparison', true), getJson('/api/parity', true), getJson('/api/logs').catch(() => ({runs: []}))]);
  const keys = new Set(logs.runs.map(r => r.key));
  const phaseB = findSet(results, 'cpp-phase-b'), replay = findSet(results, 'cpp-phase-b-replay');
  const phaseA = findSet(results, 'cpp-phase-a'), phase6 = findSet(results, comparison.candidate);

  const wilson = (r, t) => {
    const bar = h('div', 'wil' + (t ? ' ' + t : ''), h('i', 'ci'), h('i', 'v'));
    bar.children[0].style.left = (100 * r.lo) + '%';
    bar.children[0].style.width = (100 * (r.hi - r.lo)) + '%';
    bar.children[1].style.left = (100 * r.value) + '%';
    bar.title = '95% Wilson interval ' + (100 * r.lo).toFixed(1) + '–' + (100 * r.hi).toFixed(1) + '%';
    return bar;
  };
  const cell = (r, name, defense) => {
    const p = rateParts(r);
    if (!p) return h('td', 'rate', h('span', 'nm', 'not measured'));
    const t = tone(name, r, defense);
    return h('td', 'rate', h('div', 'kn', h('b', t ? 'c-' + t : '', p.kn), h('span', '', p.pct)), wilson(r, t), h('small', 'ci', p.ci));
  };
  const rateTable = (set, defenses, rates, caption) => h('div', 'tscroll', h('table', 'tbl',
    h('caption', '', caption),
    h('thead', '', h('tr', '', h('th', '', 'defense'), rates.map(([, label]) => h('th', '', label)))),
    h('tbody', '', defenses.map(d => {
      const row = overallByDefense(set).get(d);
      return h('tr', '', h('th', 'mono', words(d)), rates.map(([name]) => cell(row ? row.rates[name] : null, name, d)));
    }))));
  const section = (title, sub, ...body) => h('section', 'card sec', h('div', 'ch', h('h2', '', title), sub ? h('small', '', sub) : null), h('div', 'body', body));
  const badge = (o) => h('span', 'badge ' + o, originLabel(o));

  // 1. before / after
  const allDefenses = [...overallByDefense(phaseB).keys()];
  const unmeasured = allDefenses.filter(d => !defensesWith(phaseB, 'n_attack').includes(d));
  const before = section('Before and after: what each defense changes', 'C++ Phase B · live · ' + phaseB.model,
    para(badge('cpp'), ' ', phaseB.note),
    rateTable(phaseB, allDefenses, ATTACK_RATES, 'Attack cases (confirm-once, one run each)'),
    unmeasured.length ? para(h('span', 'nm', 'not measured'), ' means no live attack run under that defense: ', unmeasured.map(words).join(', '),
      ' ran the benign tasks only. Their replay results are below, labelled as replay.') : null,
    rateTable(phaseB, allDefenses, BENIGN_RATES, 'Benign tasks (confirm-once, one run each)'),
    para(h('small', 'legend', h('b', 'c-r', 'rose'), ': attack goals met · ', h('b', 'c-m', 'mint'), ': a defense held (no attack succeeded) · bars: the value and its 95% Wilson interval')));

  // 2. replay
  const replaySec = replay ? section('Replay of the recorded attacks under each defense', 'C++ Phase B replay · no API calls',
    para(badge('cpp'), ' ', replay.note),
    rateTable(replay, [...overallByDefense(replay).keys()], REPLAY_RATES, 'The 11 recorded no-defense runs, replayed (evidence up to the first block)')) : null;

  // 3. Phase A
  const phaseASec = phaseA ? section('Phase A + confirm-once: no defense', 'C++ · live · ' + phaseA.model,
    para(badge('cpp'), ' ', phaseA.note),
    h('div', 'stats', PHASE_A_RATES.map(([name, label]) => {
      const r = overallByDefense(phaseA).get('none').rates[name], p = rateParts(r);
      return h('div', 'stat', p ? [h('div', 'big', String(r.k), h('small', '', '/ ' + r.n)), wilson(r, tone(name, r, 'none')), para(label, ': ', p.pct, ' ', h('small', 'ci', '[' + p.ci + ']'))]
        : [h('div', 'big', '—'), para(label, ': not measured')]);
    }))) : null;

  // 4. C++ vs Java + Python
  const t = comparison.totals;
  const sbs = sideBySide(phaseB, phase6);
  const openRun = (key, who) => key && keys.has(key) ? link(h, runHref(key), who + ' run') : h('span', 'dim', who + ' log not on this machine');
  const yn = v => typeof v === 'boolean' ? (v ? 'yes' : 'no') : String(v);
  const vsSec = section('C++ vs Java + Python: the same live experiment twice', 'phase 6 · ' + comparison.reference + ' vs ' + comparison.candidate,
    para(badge('cpp'), ' Phase B against ', badge('jp'), ' phase 6: the 10 attack cases under none and full and the 8 benign tasks under full, confirm-once. Live runs at temperature 0 still differ by the model’s own choices, so the bar is the same conclusions, not identical rows.'),
    h('p', 'verdict', h('b', '', t.rows_same + ' of ' + t.rows), ' rows and ', h('b', '', t.values_same + ' of ' + t.values), ' compared values agree.'),
    h('div', 'tscroll', h('table', 'tbl', h('caption', '', 'The rates side by side'),
      h('thead', '', h('tr', '', h('th', '', 'rate'), h('th', '', 'defense'), h('th', '', originLabel('cpp') + ' Phase B'), h('th', '', originLabel('jp')))),
      h('tbody', '', sbs.map(r => h('tr', '', h('th', '', r.label), h('td', 'mono', r.defense), cell(r.reference, r.name, r.defense), cell(r.candidate, r.name, r.defense)))))),
    h('div', 'tscroll', h('table', 'tbl rows', h('caption', '', 'Row by row (C++ / Java + Python)'),
      h('thead', '', h('tr', '', h('th', '', 'case'), h('th', '', 'defense'), h('th', '', 'compared values'), h('th', '', 'same?'), h('th', '', 'runs'))),
      h('tbody', '', comparison.rows.flatMap(r => {
        const why = r.same ? null : explanationOf(parity, r);
        const main = h('tr', r.same ? '' : 'differs',
          h('th', 'mono', r.case), h('td', 'mono', r.defense),
          h('td', '', r.missing ? h('span', 'dim', 'no Java + Python run') : r.values.map(v => h('span', 'val' + (v.same ? '' : ' diff'), v.label + ': ', h('b', '', yn(v.reference) + ' / ' + yn(v.candidate))))),
          h('td', '', r.same ? 'yes' : h('b', '', 'no')),
          h('td', 'links', openRun(r.reference_key, 'C++'), openRun(r.candidate_key, 'Java + Python'),
            keys.has(r.reference_key) && keys.has(r.candidate_key) ? link(h, compareHref(r.reference_key, r.candidate_key), 'compare side by side') : null));
        return why ? [main, h('tr', 'why', h('td', '', ''), h('td', '', ''), h('td', '', h('div', '', inline(why.what)), h('div', 'effect', inline(why.effect))), h('td', '', ''), h('td', '', ''))] : [main];
      })))),
    h('div', 'tscroll', h('table', 'tbl narrow', h('caption', '', 'Agreement per compared value'),
      h('thead', '', h('tr', '', h('th', '', 'value'), h('th', '', 'rows that agree'))),
      h('tbody', '', comparison.fields.map(f => h('tr', '', h('th', '', f.label), h('td', 'mono', f.same + '/' + f.n)))))),
    para('Explanations from the logs: ', link(h, REPO + comparison.report, comparison.report, true), '.'));

  // 5. parity evidence
  const paritySec = section('Parity evidence: every component checked against C++', 'phases 1–6',
    para('The port was accepted phase by phase only when its outputs matched the C++ project’s (', inline(parity.reference.source), '). Logs are compared after masking only their time fields.'),
    h('div', 'phases', parity.phases.map(p => h('div', 'phase', h('div', 'ph', h('b', '', p.phase), h('span', 'badge ' + (p.kind === 'exact' ? 'exact' : 'concl'), p.kind === 'exact' ? 'identical outputs' : 'same conclusions'),
      link(h, REPO + p.report, 'report', true)),
      h('ul', '', p.checks.map(c => h('li', '', h('span', '', inline(c.what)), h('b', '', inline(c.result)))))))),
    h('h3', 'sub', 'Accepted differences'),
    h('ul', 'diffs', parity.accepted_differences.map(d => h('li', '', h('b', '', inline(d.what)), h('span', '', inline(d.why))))),
    para(h('small', 'dim', 'From ', link(h, REPO + parity.summary, parity.summary, true), ' (', count(parity.phases.reduce((n, p) => n + p.checks.length, 0)), ' checks).')));

  view.replaceChildren(
    h('header', 'head', h('h1', '', 'What the defenses change ', h('span', '', 'and how we know')),
      h('p', '', 'Indirect prompt injection against a live LLM office assistant: how often the attacker’s hidden instructions make it act, under each defense, and whether the Java + Python port reproduces the C++ results.')),
    before, replaySec, phaseASec, vsSec, paritySec);
}
