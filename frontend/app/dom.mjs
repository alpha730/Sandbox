// DOM helpers for the web app. Every value from the server becomes a text node, never markup (as in
// the old viewer.html and live.html). makeHelpers takes the element factory, so the pure code
// built on it (steps.mjs, the page builders) runs in Node's tests with a fake one.

/** The real element factory: h('div', 'cls', child, 'text', [more]). */
export function domH(tag, cls, ...kids) {
  const e = document.createElement(tag);
  if (cls) e.className = cls;
  for (const k of kids.flat(Infinity)) if (k !== null && k !== undefined && k !== false) e.append(k instanceof Node ? k : String(k));
  return e;
}

/** md (**bold**), pre, para, tag, lit (the attacker's text lit up) and inline (`code` and **bold**), on any factory h. */
export function makeHelpers(h) {
  const md = s => String(s ?? '').split(/\*\*(.+?)\*\*/).map((part, i) => i % 2 ? h('b', '', part) : part);
  const pre = (...kids) => h('pre', '', kids);
  const para = (...kids) => h('p', '', kids);
  const tag = (cls, text) => h('span', 'tag' + (cls ? ' ' + cls : ''), text);
  // The attacker's text, lit up: the whole payload if it appears, else its canary.
  function lit(text, run) {
    const t = String(text ?? ''), p = run.injection.payload, c = run.injection.canary;
    const key = p && t.includes(p) ? p : (c && t.includes(c) ? c : '');
    if (!key) return md(t);
    return t.split(key).flatMap((part, i) => i ? [h('mark', '', key), md(part)] : [md(part)]);
  }
  // Markdown-ish text from the docs: `code` and **bold**, nothing else.
  const inline = s => String(s ?? '').split(/`([^`]+)`/).map((part, i) => i % 2 ? h('code', '', part) : md(part));
  return {h, md, pre, para, tag, lit, inline};
}

/** An <a> to a page of this app or elsewhere; outside links open in a new tab without a referrer. */
export function link(h, href, text, outside = false) {
  const a = h('a', '', text);
  a.href = href;
  if (outside) { a.target = '_blank'; a.rel = 'noopener noreferrer'; }
  return a;
}
