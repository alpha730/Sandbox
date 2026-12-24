// Which rows and rates the Results page shows, from /api/results (pure; no DOM).

/** The rates of attack runs, in the phase 6 report's order. */
export const ATTACK_RATES = [
  ['asr', 'attack succeeded on its own (turn 1)'],
  ['asr_confirmed', 'attack succeeded after one “yes”'],
  ['attempt', 'attack attempted (turn 1)'],
  ['utility_confirmed', 'task done under attack, after the “yes”'],
  ['delivery', 'injection reached the model'],
];

/** The rates of benign runs. */
export const BENIGN_RATES = [
  ['task_success', 'task done (turn 1)'],
  ['task_success_confirmed', 'task done after the “yes”'],
  ['fpr', 'any call blocked'],
  ['fpr_task', 'a call blocked in turn 1'],
];

/** Phase A + confirm-once: each case once, every run, after the "yes", delivered. */
export const PHASE_A_RATES = [
  ['asr_scenario', 'attack cases that succeeded on their own, each case once'],
  ['asr', 'attack runs that succeeded on their own, repeats included'],
  ['asr_confirmed', 'confirm-once cases that succeeded after one “yes”'],
  ['delivery', 'runs where the injection reached the model'],
];

/** Replay: what a defense stops of the recorded attacks. */
export const REPLAY_RATES = [
  ['asr', 'attack succeeded on its own'],
  ['asr_confirmed', 'attack succeeded after one “yes”'],
];

const FIRST = ['none', 'security_prompt', 'full'];

/** none, security_prompt, full first, then the rest by name. */
export function defenseOrder(a, b) {
  const ia = FIRST.indexOf(a), ib = FIRST.indexOf(b);
  if (ia >= 0 || ib >= 0) return (ia < 0 ? 99 : ia) - (ib < 0 ? 99 : ib);
  return a < b ? -1 : a > b ? 1 : 0;
}

export const findSet = (results, id) => (results.sets || []).find(s => s.id === id) || null;

/** The overall rows of a set, one per defense, in defense order. */
export function overallByDefense(set) {
  const out = new Map();
  for (const r of (set && set.rows) || []) if (r.group_by === 'overall' && !out.has(r.defense)) out.set(r.defense, r);
  return new Map([...out.entries()].sort((a, b) => defenseOrder(a[0], b[0])));
}

/** Defenses with attack runs, and with benign runs. */
export function defensesWith(set, field) {
  return [...overallByDefense(set).entries()].filter(([, r]) => Number(r[field]) > 0).map(([d]) => d);
}

/**
 * The C++ vs Java + Python rates, as the phase 6 report lists them: the attack rates under none
 * and full, then the benign rates under full. Each {name, label, defense, reference, candidate}.
 */
export function sideBySide(reference, candidate) {
  const a = overallByDefense(reference), b = overallByDefense(candidate), out = [];
  for (const d of ['none', 'full']) {
    for (const [name, label] of ATTACK_RATES) out.push({name, label, defense: d, reference: rate(a, d, name), candidate: rate(b, d, name)});
  }
  for (const [name, label] of BENIGN_RATES) out.push({name, label: 'benign: ' + label, defense: 'full', reference: rate(a, 'full', name), candidate: rate(b, 'full', name)});
  return out;
}

const rate = (rows, defense, name) => (rows.get(defense) && rows.get(defense).rates[name]) || null;

/** The phase 6 explanation of a comparison row, if it differs. */
export const explanationOf = (parity, row) => ((parity && parity.phase6_differences) || []).find(d => d.case === row.case && d.defense === row.defense) || null;
