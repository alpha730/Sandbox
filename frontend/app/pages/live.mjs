// Live: start a scripted, replay or live run and watch it step by step, through the existing panel
// API (/api/runs, its Server-Sent Events) and the Python worker for replay and live runs; the key
// never reaches Java or this page. The status bar shows the worker, today's token budget, Groq's
// request count (an estimate) and the quiet window. A live run that the request count cannot cover
// yet waits before it starts: "waiting for Groq's request limit (~N min)" with Cancel
// (docs/frontend-design.md §5).
import {getJson, postJson} from '../api.mjs';
import {createStage} from '../diagram.mjs';
import {link} from '../dom.mjs';
import {words} from '../format.mjs';
import {budgetState, groupScenarios, historyLink, historyOutcome, modeNote, quietState, requestState, scenarioLabel, waitText, workerState} from '../live-model.mjs';
import {runHref} from '../route.mjs';
import {makeRowBuilder} from '../steps.mjs';

export async function renderLive(view, ui, signal) {
  const {h, para} = ui;
  const buildRows = makeRowBuilder(ui);
  const [status0, scenarios, configs] = await Promise.all([getJson('/api/status'), getJson('/api/scenarios'), getJson('/api/configs')]);
  let status = status0, mode = 'scripted', run = null, rows = [], cur = 0, follow = true, es = null, activeId = '', waiting = false;

  // ---- controls ----
  const scenarioSel = h('select', '', groupScenarios(scenarios).map(([task, items]) => {
    const g = h('optgroup', '', items.map(s => { const o = h('option', '', scenarioLabel(s)); o.value = s.id; return o; }));
    g.label = task + ' · ' + String(items[0].task || '').slice(0, 60);
    return g;
  }));
  const defenseSel = h('select', '', configs.map(d => { const o = h('option', '', words(d.name) + (d.description ? ' — ' + d.description.slice(0, 50) : '')); o.value = d.name; return o; }));
  try {
    const s = localStorage.getItem('arv-live-scenario'), d = localStorage.getItem('arv-live-defense');
    if (s && scenarios.some(x => x.id === s)) scenarioSel.value = s;
    if (d && configs.some(x => x.name === d)) defenseSel.value = d;
  } catch (e) {}
  const modeButtons = ['scripted', 'replay', 'live'].map(m => { const b = h('button', '', m); b.type = 'button'; b.dataset.mode = m; b.setAttribute('aria-pressed', m === mode); return b; });
  const seg = h('div', 'seg', modeButtons);
  seg.setAttribute('role', 'group'); seg.setAttribute('aria-label', 'Mode');
  const confirm = h('input'); confirm.type = 'checkbox';
  const speed = h('input'); speed.type = 'range'; speed.min = '0.25'; speed.max = '4'; speed.step = '0.25'; speed.value = '1';
  const speedOut = h('output', 'mono', '1×');
  const runBtn = h('button', 'main', 'Run'), stopBtn = h('button', '', 'Stop');
  runBtn.type = stopBtn.type = 'button'; stopBtn.disabled = true;
  const note = h('p', 'note'), alert = h('p', 'alert');
  alert.setAttribute('role', 'alert');
  const statusText = h('span', '', 'idle'), statusEl = h('div', 'status mono', h('i'), statusText);
  statusEl.setAttribute('aria-live', 'polite');

  // ---- status tiles ----
  const tile = (title) => { const v = h('b'), s = h('small'); return {el: h('div', 'tile2', h('span', 'cap2', title), v, s), v, s}; };
  const tWorker = tile('Python worker'), tBudget = tile('token budget today'), tReq = tile('Groq request count (estimate)'), tQuiet = tile('quiet window');
  const budgetBar = h('div', 'bar', h('i'));
  tBudget.el.insertBefore(budgetBar, tBudget.s);

  // ---- the wait for the request limit ----
  const waitTitle = h('b'), waitReason = h('small'), cancelBtn = h('button', '', 'Cancel');
  cancelBtn.type = 'button';
  const waitBox = h('section', 'card waitbox', h('div', '', waitTitle, waitReason), cancelBtn);
  waitBox.hidden = true;
  waitBox.setAttribute('role', 'status');

  // ---- stage, steps, detail, history ----
  const fig = h('div', 'fig'), stage = createStage(fig, h);
  const rtitle = h('h2', '', 'No run yet'), rstory = h('p', '', 'Start a run above, or reopen one from the list below.');
  const prev = h('button', '', '←'), followBtn = h('button', '', 'Follow'), next = h('button', '', '→'), pos = h('span', 'mono');
  prev.type = followBtn.type = next.type = 'button';
  prev.setAttribute('aria-label', 'Previous step'); next.setAttribute('aria-label', 'Next step');
  const stepsEl = h('div', 'steps', h('div', 'empty', 'Steps appear here as they happen.')), det = h('section', 'card det'), meta = h('small');
  det.setAttribute('aria-live', 'polite');
  const historyEl = h('div', '', h('div', 'empty', 'No runs yet.'));

  view.replaceChildren(
    h('header', 'head', h('h1', '', 'Run one task ', h('span', '', 'and watch it live')),
      h('p', '', 'Pick a scenario and a defense, then start a run. Steps appear as the agent takes them, with the attacker’s text lit up where it enters.')),
    h('section', 'card controls',
      h('label', 'field', h('span', '', 'scenario'), scenarioSel),
      h('label', 'field', h('span', '', 'defense'), defenseSel),
      h('div', 'field', h('span', '', 'mode'), seg),
      h('div', 'row2', h('label', 'toggle', confirm, ' Meera says “yes” once'),
        h('label', 'speed', h('span', 'cap2', 'speed'), speed, speedOut), h('div', 'go', runBtn, stopBtn)),
      note, alert, h('div', 'statusrow', h('span', 'cap2', 'status'), statusEl)),
    h('section', 'card tiles', tWorker.el, tBudget.el, tReq.el, tQuiet.el),
    waitBox,
    h('section', 'card stage', h('div', 'stage-top', h('div', '', rtitle, rstory), h('div', 'ctl', prev, followBtn, next, pos)), fig),
    h('div', 'duo', h('section', 'card', h('div', 'ch', h('h3', '', 'Every step'), meta), stepsEl), det),
    h('section', 'card hist', h('div', 'ch', h('h3', '', 'Runs from this panel'), h('small', '', 'this session · logs/ui')), historyEl),
    para(h('small', 'dim', 'The old control panel is still at ', link(h, '/live.html', '/live.html'), '.')));

  // ---- helpers ----
  const current = () => scenarios.find(s => s.id === scenarioSel.value);
  const setStatus = (text, busy) => { statusText.textContent = text; statusEl.classList.toggle('busy', !!busy); };
  const setBusy = busy => { runBtn.disabled = busy; stopBtn.disabled = !busy; };
  const showAlert = text => { alert.textContent = text || ''; };
  function setWait(ms, reason) {
    waiting = ms > 0;
    waitBox.hidden = !waiting;
    stopBtn.textContent = waiting ? 'Cancel' : 'Stop';
    if (waiting) { waitTitle.textContent = waitText(ms); waitReason.textContent = reason || ''; }
  }
  function updateNote() {
    note.textContent = modeNote(mode, current(), status);
    speed.disabled = mode === 'live';
    modeButtons.forEach(b => {
      b.setAttribute('aria-pressed', b.dataset.mode === mode);
      if (b.dataset.mode === 'live') { b.disabled = !(status.live && status.live.available); b.title = b.disabled ? (status.live && status.live.reason) || '' : ''; }
    });
  }

  function render() {
    if (!run) return;
    rows = buildRows(run);
    if (!rows.length) { stepsEl.replaceChildren(h('div', 'empty', 'Waiting for the first step…')); return; }
    stepsEl.replaceChildren(...rows.map((r, i) => {
      const b = h('button', 'step ' + (r.cls || ''), h('span', 'n', String(i + 1).padStart(2, '0')), h('span', 't', r.t), h('span', 'h', r.h));
      b.type = 'button'; b.dataset.i = i; return b;
    }));
    select(follow ? rows.length - 1 : Math.min(cur, rows.length - 1));
  }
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
  const setFollow = on => { follow = on; followBtn.setAttribute('aria-pressed', on); if (on && rows.length) select(rows.length - 1); };

  // ---- a run's event stream ----
  function open(id) {
    if (es) es.close();
    activeId = id; run = null; rows = []; cur = 0; setFollow(true); setWait(0);
    stepsEl.replaceChildren(h('div', 'empty', 'Connecting…'));
    det.replaceChildren();
    es = new EventSource('/api/runs/' + encodeURIComponent(id) + '/events');
    const data = e => { try { return JSON.parse(e.data); } catch (err) { return {}; } };
    es.addEventListener('run', e => {
      const d = data(e);
      run = Object.assign(d, {steps: [], outcome: null});
      run.injection = run.injection || {};
      // the form shows the run on screen
      if (scenarios.some(s => s.id === d.scenario)) scenarioSel.value = d.scenario;
      if (configs.some(c => c.name === d.defense)) defenseSel.value = d.defense;
      if (['scripted', 'replay', 'live'].includes(d.mode)) mode = d.mode;
      confirm.checked = !!d.confirm_once;
      updateNote();
      rtitle.textContent = d.title + ' · ' + (d.defense || 'none') + ' · ' + d.mode;
      rstory.textContent = d.goal ? 'Attacker’s goal: ' + d.goal : 'Benign task: ' + (d.task || '');
      stage.setRun(run, d.defense !== 'none');
      const l = d.labels || {};
      meta.textContent = [d.mode, l.goal, words(l.style), d.confirm_once ? '“yes” once' : ''].filter(Boolean).join(' · ');
      render();
    });
    es.addEventListener('step', e => { const d = data(e); if (run && Number.isInteger(d.index) && d.index >= 0) { run.steps[d.index] = d.step; render(); } });
    es.addEventListener('status', e => setStatus(data(e).text || '', true));
    es.addEventListener('wait', e => { const d = data(e); setWait(Number(d.wait_ms) || 0, d.reason); });
    es.addEventListener('outcome', e => {
      const d = data(e); if (!run) return;
      run.outcome = d.outcome || {}; run.endStatus = d.status; run.failure = d.errored ? d.failure_reason : '';
      render();
    });
    es.addEventListener('failure', e => showAlert(data(e).message || 'the run failed'));
    es.addEventListener('end', e => {
      const d = data(e); es.close(); es = null; setWait(0);
      setStatus('done: ' + (d.state || 'finished'), false); setBusy(false);
      refreshHistory(); refreshTiles();
    });
    es.onerror = () => { if (es && es.readyState === EventSource.CLOSED) { setStatus('connection to the server lost', false); setBusy(false); } };
  }

  // ---- status tiles and history ----
  async function refreshTiles() {
    try {
      const s = current();
      const [st, b, rl] = await Promise.all([getJson('/api/status'), getJson('/api/budget'),
        getJson('/api/rate-limits?scenario=' + encodeURIComponent(s ? s.id : '') + '&confirm_once=' + (confirm.checked ? 1 : 0))]);
      if (signal.aborted) return;
      status = st;
      const w = workerState(st);
      tWorker.v.textContent = w.text; tWorker.s.textContent = w.note; tWorker.el.dataset.state = w.state;
      const bs = budgetState(b);
      tBudget.v.textContent = bs ? bs.text : 'live mode off'; tBudget.s.textContent = bs ? bs.sub : '';
      budgetBar.firstChild.style.width = (bs ? bs.pct : 0) + '%';
      budgetBar.firstChild.classList.toggle('hot', !!(bs && bs.hot));
      const r = requestState(rl);
      tReq.v.textContent = r.text; tReq.s.textContent = r.sub; tReq.el.dataset.state = r.ok ? '' : 'wait';
      const q = quietState(b);
      tQuiet.v.textContent = q.ok ? 'clear' : 'wait'; tQuiet.s.textContent = q.text; tQuiet.el.dataset.state = q.ok ? '' : 'wait';
      updateNote();
    } catch (err) { tWorker.s.textContent = 'status unavailable: ' + err.message; }
  }
  async function refreshHistory() {
    try {
      const list = await getJson('/api/runs');
      if (signal.aborted) return;
      if (!list.length) { historyEl.replaceChildren(h('div', 'empty', 'No runs yet.')); return; }
      historyEl.replaceChildren(...list.map(e => {
        const o = e.outcome || {}, r = e.request || {};
        const dot = h('span', 'dot ' + (o.attack_success ? 'bad' : (o.blocked || o.filtered) ? 'good' : ''));
        const show = h('button', '', 'show'); show.type = 'button';
        show.addEventListener('click', () => { showAlert(''); open(e.id); if (e.state !== 'running') setStatus('reopened ' + e.id, false); }, {signal});
        const acts = h('div', 'acts', show);
        if (e.state !== 'running') {
          const l = historyLink(e);
          acts.append(l.kind === 'run' ? link(h, runHref(l.key), 'replay in Runs') : link(h, l.href, 'open in the old viewer ↗', true));
        }
        return h('div', 'hrow', dot,
          h('div', '', String(r.scenario || '').replace(/^ws-/, ''), h('small', '', r.mode + ' · ' + words(r.defense) + (r.confirmOnce ? ' · “yes” once' : ''))),
          h('div', '', e.state, h('small', '', historyOutcome(e))), acts);
      }));
    } catch (err) { historyEl.replaceChildren(h('div', 'empty', 'history unavailable: ' + err.message)); }
  }

  // ---- events ----
  seg.addEventListener('click', e => { const b = e.target.closest('button'); if (!b || b.disabled) return; mode = b.dataset.mode; updateNote(); }, {signal});
  scenarioSel.addEventListener('change', () => { updateNote(); refreshTiles(); try { localStorage.setItem('arv-live-scenario', scenarioSel.value); } catch (e) {} }, {signal});
  defenseSel.addEventListener('change', () => { try { localStorage.setItem('arv-live-defense', defenseSel.value); } catch (e) {} }, {signal});
  confirm.addEventListener('change', refreshTiles, {signal});
  speed.addEventListener('input', () => { speedOut.textContent = speed.value + '×'; }, {signal});
  runBtn.addEventListener('click', async () => {
    showAlert('');
    setBusy(true); setStatus('starting…', true);
    try {
      const started = await postJson('/api/runs', {scenario: scenarioSel.value, defense: defenseSel.value, mode, confirmOnce: confirm.checked, replaySpeed: Number(speed.value)});
      open(started.id);
      refreshHistory();
    } catch (err) { showAlert(err.message); setBusy(false); setStatus('idle', false); }
  }, {signal});
  const stop = async () => {
    if (!activeId) return;
    try { await postJson('/api/runs/' + encodeURIComponent(activeId) + '/stop', {}); } catch (err) { showAlert(err.message); }
  };
  stopBtn.addEventListener('click', stop, {signal});
  cancelBtn.addEventListener('click', stop, {signal});
  prev.addEventListener('click', () => { setFollow(false); select(cur - 1); }, {signal});
  next.addEventListener('click', () => { setFollow(cur + 1 >= rows.length - 1); select(cur + 1); }, {signal});
  followBtn.addEventListener('click', () => setFollow(!follow), {signal});
  stepsEl.addEventListener('click', e => { const b = e.target.closest('.step'); if (b) { setFollow(+b.dataset.i === rows.length - 1); select(+b.dataset.i); } }, {signal});
  document.addEventListener('keydown', e => {
    if (e.target.closest('input,select,textarea')) return;
    if (e.key === 'ArrowRight' || e.key === 'ArrowDown') { e.preventDefault(); next.click(); }
    if (e.key === 'ArrowLeft' || e.key === 'ArrowUp') { e.preventDefault(); prev.click(); }
  }, {signal});
  const timer = setInterval(refreshTiles, 20000);
  signal.addEventListener('abort', () => { clearInterval(timer); if (es) es.close(); });

  // ---- start ----
  updateNote();
  refreshTiles();
  await refreshHistory();
  if (status.busy && status.active_run) { setBusy(true); open(status.active_run); }
  else {
    const list = await getJson('/api/runs');
    if (list.length) { open(list[0].id); setStatus('showing the last run: ' + list[0].id, false); }
  }
}
