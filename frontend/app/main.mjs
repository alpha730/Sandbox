// The web app's shell: hash routes, the nav, the theme. Pages render into #view; each gets an
// AbortSignal that ends its listeners and timers when another page opens.
import {domH, makeHelpers} from './dom.mjs';
import {parseHash} from './route.mjs';
import {renderResults} from './pages/results.mjs';
import {renderRuns} from './pages/runs.mjs';
import {renderRun} from './pages/run.mjs';
import {renderLive} from './pages/live.mjs';
import {renderCompare} from './pages/compare.mjs';

// The fonts of the old pages, added here rather than in index.html: a stylesheet in the page holds
// module scripts back until it loads, and offline Google Fonts takes about 20 s to fail.
const fonts = document.createElement('link');
fonts.rel = 'stylesheet';
fonts.href = 'https://fonts.googleapis.com/css2?family=Geist:wght@300;400;500;600&family=Geist+Mono:wght@400;500&display=swap';
document.head.append(fonts);

const ui = makeHelpers(domH);
const {h} = ui;
const view = document.getElementById('view');
const TITLES = {results: 'Results', runs: 'Runs', run: 'Run', live: 'Live', compare: 'Compare'};
let current = null;

async function route() {
  if (current) current.abort();
  current = new AbortController();
  const signal = current.signal;
  const r = parseHash(location.hash);
  document.querySelectorAll('nav a[data-page]').forEach(a => a.setAttribute('aria-current', a.dataset.page === (r.page === 'run' ? 'runs' : r.page) ? 'page' : 'false'));
  document.title = TITLES[r.page] + ' · agent security sandbox';
  view.replaceChildren(h('p', 'loading mono', 'loading…'));
  window.scrollTo(0, 0);
  try {
    if (r.page === 'results') await renderResults(view, ui);
    else if (r.page === 'runs') await renderRuns(view, ui, r.query, signal);
    else if (r.page === 'live') await renderLive(view, ui, signal);
    else if (r.page === 'compare') await renderCompare(view, ui, r.query, signal);
    else await renderRun(view, ui, r.key, r.query, signal);
  } catch (err) {
    if (!signal.aborted) view.replaceChildren(h('section', 'card sec', h('div', 'body', h('p', 'alert', 'Cannot load this page: ' + err.message))));
  }
}

// Theme: auto (system) → light → dark, shared with the old pages.
const THEMES = ['auto', 'light', 'dark'], themeBtn = document.getElementById('theme');
function setTheme(t) {
  if (t === 'auto') delete document.documentElement.dataset.theme; else document.documentElement.dataset.theme = t;
  themeBtn.textContent = 'theme: ' + t;
  try { localStorage.setItem('agent-run-viewer-theme', t); } catch (e) {}
}
themeBtn.addEventListener('click', () => setTheme(THEMES[(THEMES.indexOf(themeBtn.textContent.slice(7)) + 1) % THEMES.length]));
try { const t = localStorage.getItem('agent-run-viewer-theme'); if (THEMES.includes(t)) setTheme(t); } catch (e) {}

window.addEventListener('hashchange', route);
route();
