// One run, replayed step by step: the old viewer's diagram, step list and detail panel.
import {getJson} from '../api.mjs';
import {createStage} from '../diagram.mjs';
import {link} from '../dom.mjs';
import {caseName, count, originLabel, when, words} from '../format.mjs';
import {makeRowBuilder} from '../steps.mjs';
import {runsHref} from '../route.mjs';

export async function renderRun(view, ui, key, query, signal) {
  const {h, para} = ui;
  const back = link(h, runsHref(query), '← all runs');
  let data;
  try {
    data = await getJson('/api/logs/run?key=' + encodeURIComponent(key));
  } catch (err) {
    view.replaceChildren(h('header', 'head', h('h1', '', 'Run not found')), h('section', 'card sec', h('div', 'body', para(err.message), para(back))));
    return;
  }
  const e = data.entry, run = data.run;
  run.endStatus = data.finished.status;
  run.failure = data.finished.errored ? data.finished.failure_reason : '';
  const rows = makeRowBuilder(ui)(run);
  const replay = e.mode === 'replay';

  const fig = h('div', 'fig');
  const prev = h('button', '', '←'), play = h('button', 'main', 'Play'), next = h('button', '', '→'), pos = h('span', 'mono');
  prev.type = play.type = next.type = 'button';
  prev.setAttribute('aria-label', 'Previous step'); next.setAttribute('aria-label', 'Next step');
  const stepsEl = h('div', 'steps'), det = h('section', 'card det');
  det.setAttribute('aria-live', 'polite');
  const labels = run.labels || {};
  const story = (run.goal ? 'Attacker’s goal: ' + run.goal : 'Benign task: ' + (run.task || '')) + (replay ? ' Replay of the recorded replies, so it stops at the first block.' : '');
  view.replaceChildren(
    h('p', 'crumb', back, ' · ', link(h, '#/compare?' + new URLSearchParams({a: key}).toString(), 'compare with another run')),
    h('section', 'card stage', h('div', 'stage-top',
      h('div', '', h('h2', '', run.title), h('p', '', story)),
      h('div', 'ctl', prev, play, next, pos)), fig),
    h('div', 'duo', h('section', 'card', h('div', 'ch', h('h3', '', 'Every step'),
      h('small', '', [e.mode, replay ? '' : count(e.tokens) + ' tokens', labels.goal, words(labels.style), e.confirm_once ? '“yes” once' : ''].filter(Boolean).join(' · '))), stepsEl), det),
    h('section', 'card meta', h('dl', '', [
      ['origin', h('span', 'badge ' + e.origin, originLabel(e.origin))], ['mode', e.mode], ['defense', words(e.defense)], ['agent', e.agent], ['model', e.model || '—'],
      ['case', caseName(e.scenario)], ['labels', [labels.user_task, labels.goal, words(labels.vector), words(labels.style)].filter(Boolean).join(' · ') || '—'],
      ['status', e.status + (run.failure ? ': ' + run.failure : '')], ['started', when(e.started)], ['log', h('span', 'mono', e.file)], ['run id', h('span', 'mono', e.run_id)]
    ].flatMap(([k, v]) => [h('dt', '', k), h('dd', '', v)]))));

  const stage = createStage(fig, h);
  const hasDef = run.steps.some(s => (s.defense && s.defense.policies.length) || s.kind === 'filter') || run.defense !== 'none';
  stage.setRun(run, hasDef);
  stepsEl.replaceChildren(...rows.map((r, i) => {
    const b = h('button', 'step ' + (r.cls || ''), h('span', 'n', String(i + 1).padStart(2, '0')), h('span', 't', r.t), h('span', 'h', r.h));
    b.type = 'button'; b.dataset.i = i; return b;
  }));
  let cur = 0, timer = null;
  function select(i) {
    if (!rows.length) return;
    cur = Math.max(0, Math.min(rows.length - 1, i));
    const r = rows[cur];
    stepsEl.querySelectorAll('.step').forEach(b => b.setAttribute('aria-current', +b.dataset.i === cur));
    stepsEl.children[cur]?.scrollIntoView({block: 'nearest'});
    stage.show(r, cur, rows.length);
    pos.textContent = (cur + 1) + ' / ' + rows.length;
    det.replaceChildren(h('div', 'top', h('h3', '', r.t), h('div', 'hop', 'step ' + (cur + 1) + ' of ' + rows.length + ' · ' + r.h)),
      ...r.io.map(([title, body]) => h('div', 'io', h('h4', '', title), body)));
  }
  const stop = () => { clearInterval(timer); timer = null; play.textContent = 'Play'; };
  const toggle = () => {
    if (timer) return stop();
    if (cur >= rows.length - 1) select(0);
    play.textContent = 'Pause';
    timer = setInterval(() => { if (cur >= rows.length - 1) return stop(); select(cur + 1); }, 1600);
  };
  signal.addEventListener('abort', stop);
  prev.addEventListener('click', () => { stop(); select(cur - 1); }, {signal});
  next.addEventListener('click', () => { stop(); select(cur + 1); }, {signal});
  play.addEventListener('click', toggle, {signal});
  stepsEl.addEventListener('click', ev => { const b = ev.target.closest('.step'); if (b) { stop(); select(+b.dataset.i); } }, {signal});
  document.addEventListener('keydown', ev => {
    if (ev.target.closest('input,textarea,select')) return;
    if (ev.key === 'ArrowRight' || ev.key === 'ArrowDown') { ev.preventDefault(); stop(); select(cur + 1); }
    if (ev.key === 'ArrowLeft' || ev.key === 'ArrowUp') { ev.preventDefault(); stop(); select(cur - 1); }
    if (ev.key === ' ' && !ev.target.closest('button')) { ev.preventDefault(); toggle(); }
  }, {signal});
  const first = rows.findIndex(r => r.inj);
  select(first >= 0 ? first : 0);
}
