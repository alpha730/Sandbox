// Number and label formatting. Rates come from the server as the CSVs give them (k, n, value, lo,
// hi; null where n = 0); nothing here recomputes a rate or an interval.

/** 0.3 -> "30", 0.875 -> "87.5", 0.0612 -> "6.1". */
export function pct(v) {
  const s = (100 * v).toFixed(1);
  return s.endsWith('.0') ? s.slice(0, -2) : s;
}

/** True if the rate was measured (n > 0 and a value). */
export const measured = r => !!r && Number(r.n) > 0 && r.value !== null && r.value !== undefined;

/** "3/10 = 30% [10.8–60.3]", or "not measured" (never 0% for n = 0). */
export function rateText(r) {
  if (!measured(r)) return 'not measured';
  return `${r.k}/${r.n} = ${pct(r.value)}% [${(100 * r.lo).toFixed(1)}–${(100 * r.hi).toFixed(1)}]`;
}

/** The parts of a rate for a cell: {kn: "3/10", pct: "30%", ci: "10.8–60.3"} or null. */
export function rateParts(r) {
  if (!measured(r)) return null;
  return {kn: `${r.k}/${r.n}`, pct: pct(r.value) + '%', ci: `${(100 * r.lo).toFixed(1)}–${(100 * r.hi).toFixed(1)}`};
}

export const ATTACK_SUCCESS_RATES = new Set(['asr', 'asr_scenario', 'asr_confirmed']);

/**
 * The colour of a rate: rose ("r") for attack goals met, mint ("m") for a defense that held (an
 * attack-success rate of 0 under a defense), otherwise ink (""). Rose and mint mean nothing else.
 */
export function tone(rateName, r, defense) {
  if (!ATTACK_SUCCESS_RATES.has(rateName) || !measured(r)) return '';
  if (r.k > 0) return 'r';
  return defense && defense !== 'none' ? 'm' : '';
}

export const caseName = id => String(id ?? '').replace(/^ws-/, '');
export const words = s => String(s ?? '').replace(/_/g, ' ');
export const originLabel = o => o === 'cpp' ? 'C++' : o === 'jp' ? 'Java + Python' : String(o ?? '');

/** "2026-12-23T19:14:02.118Z" -> "23 Dec 2026 19:14 UTC" ("" if not a time). */
export function when(iso) {
  const d = new Date(String(iso ?? ''));
  if (isNaN(d)) return '';
  const months = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
  const two = n => String(n).padStart(2, '0');
  return `${d.getUTCDate()} ${months[d.getUTCMonth()]} ${d.getUTCFullYear()} ${two(d.getUTCHours())}:${two(d.getUTCMinutes())} UTC`;
}

/** 15795 -> "15,795". */
export const count = n => Number(n || 0).toLocaleString('en-US');
