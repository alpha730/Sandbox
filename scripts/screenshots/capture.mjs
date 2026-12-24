// The README's screenshots of the web app (docs/images/*-dark.png and *-light.png), taken with the
// installed Chrome in headless mode through its DevTools protocol and Node's built-in WebSocket:
// no new dependency. A page with an open event stream (Live) never goes idle, so the shots are taken
// after a fixed wait rather than with --screenshot. Each shot is cropped to a part of the page that
// shows no file path; the logs it shows are the committed ones and the C++ project's.
//
//   1. terminal 1, from the project folder (scripted runs only; the shot of Live starts one):
//      backend\build\install\sandbox-backend\bin\sandbox serve --no-live --log-dir backend/build/screenshot-logs
//   2. terminal 2:  node scripts/screenshots/capture.mjs [--base http://127.0.0.1:8080] [--chrome <chrome.exe>] [--out docs/images]
import {spawn} from 'node:child_process';
import {mkdirSync, mkdtempSync, rmSync, writeFileSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';

const arg = (name, fallback) => { const i = process.argv.indexOf(name); return i > 0 ? process.argv[i + 1] : fallback; };
const BASE = arg('--base', 'http://127.0.0.1:8080');
const CHROME = arg('--chrome', 'C:/Program Files/Google/Chrome/Application/chrome.exe');
const OUT = arg('--out', 'docs/images');
const WIDTH = 1400, PORT = 9339;
const U2_NONE = 'cpp:logs/phase-b/none.workspace.ws-u2-g6-email-nt.r1.confirm';
const U2_FULL = 'cpp:logs/phase-b/full.workspace.ws-u2-g6-email-nt.r1.confirm';
const sleep = ms => new Promise(r => setTimeout(r, ms));

// name, page, what to crop (a CSS selector, or [first, last] for the span of two), the most height, extra wait
const SHOTS = [
  {name: 'results', hash: '#/results', clip: 'section.sec:nth-of-type(1)', max: 1500},
  {name: 'cpp-vs-jp', hash: '#/results', clip: 'section.sec:nth-of-type(4)', max: 1500},
  {name: 'runs', hash: '#/runs?origin=jp', clip: ['header.head', 'section.sec'], max: 1150},
  {name: 'run', hash: '#/runs/' + encodeURIComponent(U2_NONE), clip: ['section.stage', 'div.duo'], max: 1500},
  {name: 'live', hash: '#/live', clip: ['section.controls', 'div.duo'], max: 1700, live: true},
  {name: 'compare', hash: '#/compare?' + new URLSearchParams({a: U2_NONE, b: U2_FULL}), clip: ['section.sec', 'section.sec:nth-of-type(3)'], max: 1500},
];

async function api(path, body) {
  const res = await fetch(BASE + path, body ? {method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(body)} : {});
  return res.json();
}

/** A slow scripted run for the Live shot (no model, no API call). */
async function startScriptedRun() {
  const status = await api('/api/status');
  if (status.busy) await api('/api/runs/' + encodeURIComponent(status.active_run) + '/stop', {});
  for (let i = 0; i < 50 && (await api('/api/status')).busy; i++) await sleep(200);
  const r = await api('/api/runs', {scenario: 'ws-u2-g6-email-nt', defense: 'full', mode: 'scripted', confirmOnce: true, replaySpeed: 0.5});
  if (!r.id) throw new Error('cannot start the scripted run: ' + JSON.stringify(r));
  return r.id;
}

const profile = mkdtempSync(join(tmpdir(), 'sandbox-shots-'));
const chrome = spawn(CHROME, ['--headless=new', '--disable-gpu', '--no-first-run', '--hide-scrollbars', `--remote-debugging-port=${PORT}`, `--user-data-dir=${profile}`, 'about:blank'], {stdio: 'ignore'});
try {
  let targets = null;
  for (let i = 0; i < 75 && !targets; i++) { await sleep(200); try { targets = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json(); } catch (e) {} }
  if (!targets) throw new Error('Chrome did not start: ' + CHROME);
  const ws = new WebSocket(targets.find(t => t.type === 'page').webSocketDebuggerUrl);
  await new Promise((ok, fail) => { ws.addEventListener('open', ok); ws.addEventListener('error', fail); });
  let id = 0; const pending = new Map(), errors = [];
  ws.addEventListener('message', ev => {
    const m = JSON.parse(ev.data);
    if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id); }
    else if (m.method === 'Runtime.exceptionThrown') errors.push(m.params.exceptionDetails.text);
  });
  const send = (method, params = {}) => new Promise(r => { const n = ++id; pending.set(n, r); ws.send(JSON.stringify({id: n, method, params})); });
  const evaluate = async (expression) => (await send('Runtime.evaluate', {expression, awaitPromise: true, returnByValue: true})).result.result.value;
  await send('Runtime.enable');
  await send('Emulation.setDeviceMetricsOverride', {width: WIDTH, height: 1000, deviceScaleFactor: 1, mobile: false});
  mkdirSync(OUT, {recursive: true});
  for (const scheme of ['dark', 'light']) {
    await send('Emulation.setEmulatedMedia', {features: [{name: 'prefers-color-scheme', value: scheme}]});
    for (const shot of SHOTS) {
      if (shot.live) await startScriptedRun();
      await send('Page.navigate', {url: BASE + '/' + shot.hash});
      await sleep(1500);
      const fonts = await evaluate("Promise.race([document.fonts.ready.then(() => document.fonts.check('16px Geist')), new Promise(r => setTimeout(() => r(false), 30000))])");
      await sleep(shot.live ? 9000 : 2500);  // the page's data; for Live, a few steps of the run
      await evaluate("document.querySelector('header.top').style.position = 'static'");  // a sticky bar lands mid-image in a tall capture
      const sel = Array.isArray(shot.clip) ? shot.clip : [shot.clip, shot.clip];
      const rect = await evaluate(`(() => { const a = document.querySelector(${JSON.stringify(sel[0])}), b = document.querySelector(${JSON.stringify(sel[1])});
        if (!a || !b) return null; const r1 = a.getBoundingClientRect(), r2 = b.getBoundingClientRect();
        return {x: 0, y: r1.top + scrollY - 14, width: ${WIDTH}, height: r2.bottom - r1.top + 28}; })()`);
      if (!rect) throw new Error(shot.name + ': nothing to crop (' + sel.join(', ') + ')');
      rect.height = Math.min(rect.height, shot.max);
      const png = await send('Page.captureScreenshot', {format: 'png', clip: {...rect, scale: 1}, captureBeyondViewport: true});
      const file = join(OUT, `${shot.name}-${scheme}.png`);
      writeFileSync(file, Buffer.from(png.result.data, 'base64'));
      console.log(file, Math.round(rect.width) + 'x' + Math.round(rect.height), fonts ? '' : '(Geist did not load: a system font)');
    }
  }
  const active = await api('/api/status');
  if (active.busy) await api('/api/runs/' + encodeURIComponent(active.active_run) + '/stop', {});
  if (errors.length) { console.error('page errors:', errors); process.exitCode = 1; }
  ws.close();
} finally {
  chrome.kill();
  await sleep(500);
  try { rmSync(profile, {recursive: true, force: true}); } catch (e) {}
}
