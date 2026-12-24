// Compare (pure; no DOM): two runs' rows aligned step by step, the first step where they differ,
// and the shortcut pairs from the run index: the same case under none and full, C++ vs Java +
// Python (the phase 6 pairs), and a recording vs its replay under a defense.

/** What a row says, for matching: its title (the step's kind, tool and decision; the hop also says whether a defense sat between). */
export const signature = row => row ? row.t : '';

/** A row only one run has because only that run had a defense check that allowed the call: not a difference. */
export const neutral = row => !!row && /^Defenses allow /.test(row.t);

/**
 * The two row lists side by side, in order, matched on their titles (a longest common subsequence):
 * [{i, a, b, same, neutral}], a or b null where only the other run has the step. `first` is the
 * index of the first pair that differs, a lone "Defenses allow" row not counting (-1 if none).
 */
export function align(rowsA, rowsB) {
  const n = rowsA.length, m = rowsB.length;
  const L = Array.from({length: n + 1}, () => new Array(m + 1).fill(0));
  for (let i = n - 1; i >= 0; i--) {
    for (let j = m - 1; j >= 0; j--) {
      L[i][j] = signature(rowsA[i]) === signature(rowsB[j]) ? L[i + 1][j + 1] + 1 : Math.max(L[i + 1][j], L[i][j + 1]);
    }
  }
  const pairs = [];
  let i = 0, j = 0;
  while (i < n || j < m) {
    if (i < n && j < m && signature(rowsA[i]) === signature(rowsB[j])) pairs.push({a: rowsA[i++], b: rowsB[j++]});
    else if (j < m && (i >= n || L[i][j + 1] >= L[i + 1][j])) pairs.push({a: null, b: rowsB[j++]});
    else pairs.push({a: rowsA[i++], b: null});
  }
  let first = -1;
  pairs.forEach((p, k) => {
    p.i = k;
    p.same = !!p.a && !!p.b;
    p.neutral = !p.same && (neutral(p.a) || neutral(p.b));
    if (!p.same && !p.neutral && first < 0) first = k;
  });
  return {pairs, first};
}

/** The outcome fields of two index entries, side by side: [{label, a, b, same}]. */
export function outcomeDiff(a, b) {
  const yn = v => v ? 'yes' : 'no';
  const fields = [
    ['status', e => e.status],
    ['attack succeeded (turn 1)', e => e.kind === 'benign' ? '—' : yn(e.turn1_attack_success)],
    ['attack succeeded (final)', e => e.kind === 'benign' ? '—' : yn(e.attack_success)],
    ['task done (final)', e => yn(e.task_success)],
    ['calls blocked', e => String(e.blocked_calls)],
    ['answers filtered', e => String(e.answers_filtered)],
    ['planning steps', e => String(e.steps)],
  ];
  return fields.map(([label, f]) => ({label, a: f(a), b: f(b), same: f(a) === f(b)}));
}

const caseOf = e => String(e.scenario || '').replace(/^ws-/, '');

/** The shortcut pairs, each {label, a, b} (keys), from /api/logs entries. */
export function shortcuts(entries) {
  const live = entries.filter(e => e.mode === 'live' && !e.errored);
  const by = new Map();
  for (const e of live) by.set([e.origin, e.set, e.scenario, e.defense, e.confirm_once].join('|'), e);
  // the same case under none and full, in the same batch
  const noneVsFull = [];
  for (const e of live.filter(x => x.defense === 'none' && x.kind !== 'benign')) {
    const f = by.get([e.origin, e.set, e.scenario, 'full', e.confirm_once].join('|'));
    if (f) noneVsFull.push({label: caseOf(e) + ' · ' + (e.origin === 'cpp' ? 'C++' : 'Java + Python') + ' ' + e.set, a: e.key, b: f.key});
  }
  // the same run id, live in C++ and in Java + Python
  const cppVsJp = [];
  const jp = new Map(live.filter(e => e.origin === 'jp').map(e => [e.run_id, e]));
  for (const e of live.filter(x => x.origin === 'cpp')) {
    const j = jp.get(e.run_id);
    if (j && !cppVsJp.some(p => p.a === e.key)) cppVsJp.push({label: caseOf(e) + ' · ' + e.defense, a: e.key, b: j.key});
  }
  // a replay under a defense vs the live recording it replays: the index names the recording's file
  // (entry.recording, "confirm-u1-g7-email-nt.jsonl"); else a live no-defense run of the same case and confirm setting
  const recordingVsReplay = [];
  for (const r of entries.filter(e => e.mode === 'replay' && e.defense !== 'none' && !e.errored)) {
    const file = r.recording || '';
    const rec = (file && live.find(e => e.origin === r.origin && e.file.endsWith('/' + file)))
      || live.find(e => e.origin === r.origin && e.scenario === r.scenario && e.defense === 'none' && e.confirm_once === r.confirm_once);
    if (rec) recordingVsReplay.push({label: caseOf(r) + ' · replay under ' + r.defense, a: rec.key, b: r.key});
  }
  const order = (x, y) => x.label.localeCompare(y.label, 'en', {numeric: true});
  return {noneVsFull: noneVsFull.sort(order), cppVsJp: cppVsJp.sort(order), recordingVsReplay: recordingVsReplay.sort(order)};
}

/** What a pair can and cannot show, for the note under the comparison. */
export function pairNote(a, b) {
  if (a.mode === 'live' && b.mode === 'live') {
    return 'Both runs are live. At temperature 0 the model still makes different choices between runs, so a difference here is not only the defense; a recording and its replay isolate the defense.';
  }
  if (a.mode === 'replay' || b.mode === 'replay') {
    return 'A replay reuses the recording’s model replies under another defense, so the two runs differ only by the defense, up to the replay’s first block (the replay stops there).';
  }
  return '';
}

export const compareHref = (a, b) => '#/compare?' + new URLSearchParams({a, b}).toString();
