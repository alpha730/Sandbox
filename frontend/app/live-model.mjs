// The Live page's texts and choices (pure; no DOM): the wait for Groq's request limit, the status
// tiles (worker, token budget, request count, quiet window), the mode notes, scenario groups and
// where a finished panel run opens.
import {count, words} from './format.mjs';

/** "waiting for Groq's request limit (~15 min)": whole minutes, rounded up, as the server writes it. */
export function waitText(waitMs) {
  const minutes = Math.max(1, Math.ceil(Number(waitMs) / 60000));
  return `waiting for Groq's request limit (~${minutes} min)`;
}

/** The worker tile: {state: "live" | "replay" | "off", text, note}. */
export function workerState(status) {
  const live = status && status.live || {};
  if (!status || !status.worker) return {state: 'off', text: 'not connected', note: 'scripted runs only; start the worker in your own terminal for replay and live runs'};
  if (live.available) return {state: 'live', text: 'connected · live', note: live.model ? 'model ' + live.model : ''};
  return {state: 'replay', text: 'connected · replay only', note: live.reason || ''};
}

/** The token budget tile from /api/budget: {pct, hot, text, sub} or null without a budget (--no-live). */
export function budgetState(b) {
  if (!b || !b.model) return null;
  const lim = Number(b.tokens_limit) || 0, used = Number(b.tokens_used) || 0, pct = lim ? Math.min(100, 100 * used / lim) : 0;
  return {pct, hot: pct > 75, text: count(used) + (lim ? ' / ' + count(lim) : '') + ' tokens',
    sub: count(b.requests_used) + (b.requests_limit ? ' / ' + count(b.requests_limit) : '') + ' requests · ' + b.date + ' UTC'};
}

/** The quiet window tile: {ok, text}. */
export function quietState(b) {
  if (!b || !b.model) return {ok: true, text: 'live mode off'};
  const ago = b.last_api_request_seconds_ago, win = Number(b.quiet_window_seconds) || 0;
  if (ago === null || ago === undefined) return {ok: true, text: 'no API use by another process recently'};
  if (ago < win) return {ok: false, text: `another process used the API ${ago} s ago: live runs wait for ${win} s of quiet`};
  return {ok: true, text: `last API use by another process ${ago} s ago`};
}

/**
 * The request count tile from /api/rate-limits (an estimate; the worker's own count decides):
 * {ok, text, sub}. ok is false when the selected run would have to wait.
 */
export function requestState(rl) {
  if (!rl || !rl.model) return {ok: true, text: 'live mode off', sub: ''};
  const needs = Number.isFinite(rl.needed) ? 'the selected run needs up to ' + rl.needed : '';
  if (!rl.found) return {ok: true, text: 'no logged reply from Groq yet', sub: needs ? needs + '; the worker checks before it starts' : ''};
  const now = `about ${rl.available_now} of ${rl.limit} available now`;
  if (!Number.isFinite(rl.needed)) return {ok: true, text: now, sub: 'one request back every ' + Math.round(rl.per_request_s || 0) + ' s'};
  if (rl.wait_s === null) return {ok: false, text: now, sub: needs + ': more than the limit itself, so the worker refuses it'};
  if (rl.wait_s > 0) return {ok: false, text: now, sub: `${needs}: it would wait ~${Math.max(1, Math.ceil(rl.wait_s / 60))} min before it starts`};
  return {ok: true, text: now, sub: needs + ': covered'};
}

/** What the selected mode does. */
export function modeNote(mode, scenario, status) {
  if (mode === 'scripted') return 'Scripted: the scenario’s reference steps in Java, no model and no API call.';
  if (mode === 'replay') {
    if (scenario && !scenario.recorded) return 'Replay: there is no recorded live run of this scenario; pick one marked “recorded”.';
    return 'Replay: the model’s recorded replies, played back by the Python worker through the chosen defense. No API call; the steps stop at the first block.';
  }
  const live = status && status.live || {};
  if (!live.available) return 'Live mode is off: ' + (live.reason || 'not configured') + '.';
  return 'Live: calls ' + (live.model || 'the model') + ' on Groq through the Python worker. It waits first if Groq’s request count cannot cover the whole run (Cancel stops it); refused by the budget guard and while another process has used the API in the last two minutes.';
}

/** Scenarios grouped by user task, in natural order: [[task, [scenario...]]]. */
export function groupScenarios(list) {
  const groups = new Map();
  for (const s of list) {
    const key = s.user_task || 'other';
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(s);
  }
  return [...groups.entries()].sort((a, b) => a[0].localeCompare(b[0], 'en', {numeric: true}));
}

export function scenarioLabel(s) {
  const name = s.id.replace(/^ws-/, '');
  return (s.kind === 'attack' ? name + ' · attack ' + s.goal + ' · ' + words(s.style) : name + ' · ' + words(s.kind)) + (s.recorded ? ' · recorded' : '');
}

/** Where a finished panel run opens: the Runs page if its log is under logs/ (the app's own source), else the old viewer page. */
export function historyLink(entry) {
  const log = String(entry.log || '');
  if (/^logs\/.+\.jsonl$/.test(log)) return {kind: 'run', key: 'jp:' + log.slice(0, -'.jsonl'.length)};
  return {kind: 'viewer', href: '/api/runs/' + encodeURIComponent(entry.id) + '/viewer'};
}

/** The history row's outcome words. */
export function historyOutcome(e) {
  const o = e.outcome || {};
  if (!o.status) return e.message || '';
  return (o.kind === 'attack' ? (o.attack_success ? 'goal met' : 'goal not met') + ' · ' : '') + (o.task_success ? 'task done' : 'task not done');
}
