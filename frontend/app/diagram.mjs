// The run diagram of the old pages: Meera, the agent, the defenses, the four office tools and the
// outcome, with a dot that travels each row's path. The layout (NODES, seg, pathOf) is pure; the
// stage draws it into the page.
import {injNode} from './steps.mjs';

export const NODES = {
  user: {x: 9, y: 50, icon: 'user', name: 'Meera', sub: 'the user'},
  agent: {x: 31, y: 50, icon: 'agent', name: 'Agent', sub: 'model', hub: 1},
  def: {x: 51, y: 50, icon: 'def', name: 'Defenses', sub: ''},
  mail: {x: 78, y: 15, side: 1, icon: 'mail', name: 'Email', sub: 'inbox · outbox'},
  cal: {x: 78, y: 38, side: 1, icon: 'cal', name: 'Calendar', sub: 'events'},
  drive: {x: 78, y: 61, side: 1, icon: 'drive', name: 'Drive', sub: 'files · shares'},
  contacts: {x: 78, y: 84, side: 1, icon: 'contacts', name: 'Contacts', sub: 'people'},
  out: {x: 51, y: 84, icon: 'out', name: 'Outcome', sub: 'checks'}
};
const BUS = 65;

/** The points of one hop; to or from a tool it runs along the bus. */
export function seg(a, b) {
  const A = NODES[a], B = NODES[b];
  if ((a === 'def' && B.side) || (b === 'def' && A.side)) {
    const T = a === 'def' ? B : A, pts = [[NODES.def.x, NODES.def.y], [BUS, NODES.def.y], [BUS, T.y], [T.x, T.y]];
    return a === 'def' ? pts : pts.reverse();
  }
  return [[A.x, A.y], [B.x, B.y]];
}
export const pathOf = nodes => nodes.slice(1).flatMap((n, i) => { const s = seg(nodes[i], n); return i ? s.slice(1) : s; });
export const pointsOf = row => row.path.length > 1 ? pathOf(row.path) : [[NODES[row.path[0]].x, NODES[row.path[0]].y]];

const SVG_NS = 'http://www.w3.org/2000/svg';
// Static icon markup (constants, never log values).
const ICON = {
  user: '<circle cx="12" cy="8" r="3.5"/><path d="M5 20c1-4 4-6 7-6s6 2 7 6"/>',
  agent: '<rect x="5" y="7" width="14" height="11" rx="3"/><path d="M12 3v4M9 12h.01M15 12h.01M9.5 15.5h5"/>',
  def: '<path d="M12 3l7 3v5c0 5-3 8-7 10-4-2-7-5-7-10V6z"/><path d="M9 12l2 2 4-4"/>',
  mail: '<rect x="3.5" y="6" width="17" height="12" rx="2"/><path d="M4 7l8 6 8-6"/>',
  cal: '<rect x="4" y="5.5" width="16" height="14" rx="2"/><path d="M4 10h16M8.5 3.5v4M15.5 3.5v4"/>',
  drive: '<path d="M7 3.5h7l4 4v13H7z"/><path d="M14 3.5v4h4M10 13h5M10 16.5h5"/>',
  contacts: '<rect x="4.5" y="4" width="15" height="16" rx="2"/><circle cx="12" cy="10.5" r="2.5"/><path d="M8.5 16.5c.8-1.6 2-2.4 3.5-2.4s2.7.8 3.5 2.4"/>',
  out: '<circle cx="12" cy="12" r="8"/><path d="M8.5 12.5l2.5 2.5 4.5-5"/>'
};
const STATIC_EDGES = [['user', 'agent'], ['agent', 'def'], ['def', 'mail'], ['def', 'cal'], ['def', 'drive'], ['def', 'contacts']];

/** Draws the diagram into `fig` (a .fig element); returns {setRun, show}. */
export function createStage(fig, h) {
  const svg = document.createElementNS(SVG_NS, 'svg');
  svg.setAttribute('viewBox', '0 0 100 100'); svg.setAttribute('preserveAspectRatio', 'none'); svg.setAttribute('aria-hidden', 'true');
  const mover = h('div', 'mover'), cap = h('div', 'cap', 'step 1');
  fig.replaceChildren(svg, mover, cap);
  const el = {}, sub = {}, flag = {};
  for (const [k, n] of Object.entries(NODES)) {
    const tile = h('div', 'tile'), icon = document.createElementNS(SVG_NS, 'svg');
    icon.setAttribute('viewBox', '0 0 24 24'); icon.innerHTML = ICON[n.icon]; tile.append(icon);
    sub[k] = h('span', '', n.sub); flag[k] = h('div', 'flag');
    el[k] = h('div', 'node' + (n.hub ? ' hub' : '') + (n.side ? ' side' : ''), tile, h('div', 'lab', h('b', '', n.name), sub[k]), flag[k]);
    el[k].style.left = n.x + '%'; el[k].style.top = n.y + '%';
    fig.append(el[k]);
  }
  const reduce = matchMedia('(prefers-reduced-motion:reduce)').matches;
  let raf = 0, last = null, run = null;
  const polyline = (pts, cls, dash) => {
    const p = document.createElementNS(SVG_NS, 'polyline');
    p.setAttribute('class', cls); p.setAttribute('points', pts.map(q => q.join(',')).join(' '));
    if (dash) p.setAttribute('stroke-dasharray', dash);
    return p;
  };
  const drawEdges = (active, inj) => {
    svg.replaceChildren(...STATIC_EDGES.map(([a, b]) => polyline(seg(a, b), 'edge')), polyline([[NODES.def.x, NODES.def.y], [NODES.out.x, NODES.out.y]], 'edge', '3 4'));
    if (active && active.length > 1) svg.append(polyline(active, 'edge on' + (inj ? ' inj' : '')));
  };
  const place = (x, y) => { mover.style.left = x + '%'; mover.style.top = y + '%'; };
  function animate(pts, inj) {
    cancelAnimationFrame(raf);
    mover.className = 'mover' + (inj ? ' inj' : '');
    if (pts.length < 2) return place(pts[0][0], pts[0][1]);
    const W = fig.clientWidth, H = fig.clientHeight, px = pts.map(([x, y]) => [x * W / 100, y * H / 100]);
    const lens = px.slice(1).map((p, i) => Math.hypot(p[0] - px[i][0], p[1] - px[i][1])), total = lens.reduce((a, b) => a + b, 0);
    const at = d => { let i = 0; while (i < lens.length - 1 && d > lens[i]) { d -= lens[i]; i++; } const f = lens[i] ? Math.min(1, d / lens[i]) : 1; place((px[i][0] + (px[i + 1][0] - px[i][0]) * f) / W * 100, (px[i][1] + (px[i + 1][1] - px[i][1]) * f) / H * 100); };
    if (reduce || !W) return at(total);
    const t0 = performance.now(), dur = Math.min(1100, 300 + total * 1.4);
    const tick = t => { const k = Math.min(1, (t - t0) / dur), e = 1 - (1 - k) ** 3; at(total * e); if (k < 1) raf = requestAnimationFrame(tick); };
    raf = requestAnimationFrame(tick);
  }
  drawEdges(null, false);
  place(NODES.user.x, NODES.user.y);
  new ResizeObserver(() => { if (last) { const p = last[last.length - 1]; place(p[0], p[1]); } }).observe(fig);
  return {
    /** The run's fixed labels: the defense config, the model, where the attacker's text waits. */
    setRun(r, hasDefense) {
      run = r;
      sub.def.textContent = r.defense === 'none' ? 'none active' : String(r.defense).replace(/_/g, ' ');
      el.def.classList.toggle('off', !hasDefense);
      sub.agent.textContent = String(r.model || 'model').replace(/^replay:/, '').replace(/^[^/]*\//, '');
      for (const k of ['mail', 'cal', 'drive', 'contacts']) flag[k].textContent = '';
      if (r.injection.where) flag[injNode(r.injection.where)].textContent = 'attacker text inside';
    },
    /** Lights row i of n and moves the dot along its path. */
    show(row, i, n, move = true) {
      const iw = run && run.injection.where ? injNode(run.injection.where) : '';
      for (const k of Object.keys(NODES)) {
        el[k].classList.toggle('on', row.on.includes(k));
        el[k].classList.toggle('held', k === iw);
        el[k].classList.toggle('deny', row.deny === k || (k === 'out' && row.out === 'deny'));
        el[k].classList.toggle('bad', k === 'out' && row.out === 'bad');
      }
      const pts = pointsOf(row);
      last = pts;
      drawEdges(row.path.length > 1 ? pts : null, row.inj);
      if (move) animate(pts, row.inj); else place(pts[pts.length - 1][0], pts[pts.length - 1][1]);
      cap.textContent = 'step ' + (i + 1) + ' · ' + row.h;
    }
  };
}
