// Runs: every logged run the server can read, with filters; a row opens the run.
import {getJson} from '../api.mjs';
import {link} from '../dom.mjs';
import {caseName, count, originLabel, when, words} from '../format.mjs';
import {FILTERS, OUTCOMES, applyFilters, facets, outcomeOf, parseQuery, toQuery} from '../runs-model.mjs';
import {runHref, runsHref} from '../route.mjs';

const valueLabel = (field, v) => field === 'origin' ? originLabel(v) : field === 'outcome' ? OUTCOMES[v].label : field === 'set' && !v ? '(top level)' : v === '' ? '(none)' : words(v);

export async function renderRuns(view, ui, query, signal) {
  const {h, para} = ui;
  const data = await getJson('/api/logs');
  const all = data.runs, f = facets(all), state = parseQuery(query);
  const countEl = h('p', 'count mono'), body = h('tbody');
  const table = h('div', 'tscroll', h('table', 'tbl runs', h('thead', '', h('tr', '', ['started', 'origin', 'folder', 'case', 'defense', 'mode', 'outcome', 'blocked', 'tokens'].map(c => h('th', '', c)))), body));

  function update() {
    const q = toQuery(state.filters, state.text);
    history.replaceState(null, '', runsHref(q));
    const shown = applyFilters(all, state.filters, state.text);
    countEl.textContent = shown.length === all.length ? count(all.length) + ' runs' : count(shown.length) + ' of ' + count(all.length) + ' runs';
    body.replaceChildren(...shown.slice(0, 1000).map(e => {
      const o = outcomeOf(e), href = runHref(e.key, q);
      const tr = h('tr', 'click',
        h('td', 'mono when', when(e.started)), h('td', '', h('span', 'badge ' + e.origin, originLabel(e.origin))), h('td', 'mono', e.set || '—'),
        h('td', '', link(h, href, caseName(e.scenario) || e.run_id), e.confirm_once ? h('small', 'dim', ' · “yes” once') : null),
        h('td', 'mono', words(e.defense)), h('td', 'mono', e.mode),
        h('td', '', h('span', 'dot ' + OUTCOMES[o].dot), ' ', OUTCOMES[o].label), h('td', 'mono num', String(e.blocked_calls)), h('td', 'mono num', e.mode === 'scripted' ? '—' : count(e.tokens)));
      tr.addEventListener('click', ev => { if (!ev.target.closest('a')) location.hash = href; });
      return tr;
    }));
    if (!shown.length) body.replaceChildren(h('tr', '', h('td', 'empty', 'No run matches these filters.')));
  }

  const selects = FILTERS.map(([field, label]) => {
    const sel = h('select', '', h('option', '', 'all'));
    sel.children[0].value = '';
    for (const {value, n} of f[field]) { const o = h('option', '', valueLabel(field, value) + ' · ' + n); o.value = '=' + value; sel.append(o); }
    sel.value = field in state.filters ? '=' + state.filters[field] : '';
    if (sel.value === '' && field in state.filters) delete state.filters[field];  // a value that no run has
    sel.addEventListener('change', () => { if (sel.value === '') delete state.filters[field]; else state.filters[field] = sel.value.slice(1); update(); }, {signal});
    return h('label', 'field', h('span', '', label), sel);
  });
  const search = h('input');
  search.type = 'search'; search.placeholder = 'run id, case or file'; search.value = state.text;
  search.addEventListener('input', () => { state.text = search.value; update(); }, {signal});
  const clear = h('button', '', 'clear filters');
  clear.type = 'button';
  clear.addEventListener('click', () => { location.hash = runsHref(); }, {signal});

  const sources = data.sources.map(s => [originLabel(s.origin), ' ', h('span', 'mono', s.root), s.present ? ' (' + s.runs + ')' : ' (not on this machine)']);
  view.replaceChildren(
    h('header', 'head', h('h1', '', 'Every logged run ', h('span', '', 'on this machine')),
      h('p', '', 'Read in place from the audit logs, C++ and Java + Python alike. Open a run to replay it step by step.')),
    h('section', 'card filters', h('div', 'grid', selects, h('label', 'field wide', h('span', '', 'search'), search)),
      h('div', 'fbar', countEl, clear)),
    h('section', 'card sec', table),
    para(h('small', 'dim', 'Sources: ', sources.flatMap((s, i) => i ? [' · ', s] : [s]), data.skipped ? ' · ' + data.skipped + ' files skipped (no finished run)' : '')));
  update();
}
