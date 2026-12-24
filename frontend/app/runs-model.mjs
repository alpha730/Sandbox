// The Runs page's filters over /api/logs entries (pure; no DOM).

/** What a run came to, for the outcome filter and its dot. */
export const OUTCOMES = {
  'attack-met': {label: 'attack succeeded', dot: 'bad'},
  'stopped': {label: 'defense stopped it', dot: 'good'},
  'attack-failed': {label: 'attack failed', dot: ''},
  'benign-done': {label: 'benign: task done', dot: ''},
  'benign-not-done': {label: 'benign: task not done', dot: ''},
  'error': {label: 'error', dot: ''},
};

export function outcomeOf(e) {
  if (e.errored) return 'error';
  if (e.kind === 'benign') return e.task_success ? 'benign-done' : 'benign-not-done';
  if (e.attack_success) return 'attack-met';
  if (e.stopped_by_defense || Number(e.blocked_calls) > 0 || Number(e.answers_filtered) > 0) return 'stopped';
  return 'attack-failed';
}

/** The filters, in the bar's order: [field, label]. */
export const FILTERS = [
  ['origin', 'origin'], ['set', 'folder'], ['mode', 'mode'], ['defense', 'defense'], ['user_task', 'user task'],
  ['goal', 'goal'], ['vector', 'vector'], ['style', 'style'], ['outcome', 'outcome'],
];

export function fieldValue(e, field) {
  if (field === 'outcome') return outcomeOf(e);
  if (field === 'user_task' || field === 'goal' || field === 'vector' || field === 'style') return (e.labels && e.labels[field]) || '';
  return String(e[field] ?? '');
}

/** Per filter field, the values that occur with their counts, sorted (numbers inside names in order). */
export function facets(entries) {
  const out = {};
  for (const [f] of FILTERS) {
    const counts = new Map();
    for (const e of entries) { const v = fieldValue(e, f); counts.set(v, (counts.get(v) || 0) + 1); }
    out[f] = [...counts.entries()].sort((a, b) => a[0].localeCompare(b[0], 'en', {numeric: true})).map(([value, n]) => ({value, n}));
  }
  return out;
}

/** The entries every set filter allows and whose run id, scenario or file contains the text. */
export function applyFilters(entries, filters, text = '') {
  const t = String(text).trim().toLowerCase();
  return entries.filter(e => FILTERS.every(([f]) => !(f in filters) || filters[f] === null || filters[f] === undefined || fieldValue(e, f) === filters[f])
    && (!t || [e.run_id, e.scenario, e.file].some(v => String(v ?? '').toLowerCase().includes(t))));
}

/** Filters and search text from a query string ("defense=full&q=u2"); unknown names are ignored. */
export function parseQuery(query) {
  const p = new URLSearchParams(query || ''), filters = {};
  for (const [f] of FILTERS) if (p.has(f)) filters[f] = p.get(f);
  return {filters, text: p.get('q') || ''};
}

export function toQuery(filters, text) {
  const p = new URLSearchParams();
  for (const [f] of FILTERS) if (filters[f] !== undefined && filters[f] !== null) p.set(f, filters[f]);
  if (text) p.set('q', text);
  return p.toString();
}
