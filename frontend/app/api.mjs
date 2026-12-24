// GET requests to this server's read-only API. Errors carry the server's own message.

const cache = new Map();

/** The JSON of `path`; with `keep`, one fetch per page load (results, comparison, parity do not change while the server runs). */
export async function getJson(path, keep = false) {
  if (keep && cache.has(path)) return cache.get(path);
  const p = (async () => {
    const res = await fetch(path, {headers: {'Accept': 'application/json'}});
    let body = null;
    try { body = await res.json(); } catch (e) { body = {error: 'unexpected answer from the server (HTTP ' + res.status + ')'}; }
    if (!res.ok) throw new Error(body && body.error ? body.error : 'HTTP ' + res.status);
    return body;
  })();
  if (keep) { cache.set(path, p); p.catch(() => cache.delete(path)); }
  return p;
}

/** POSTs JSON to the panel API (the browser adds this page's Origin, which the server checks). */
export async function postJson(path, body) {
  const res = await fetch(path, {method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(body)});
  let out = null;
  try { out = await res.json(); } catch (e) { out = {error: 'unexpected answer from the server (HTTP ' + res.status + ')'}; }
  if (!res.ok) throw new Error(out && out.error ? out.error : 'HTTP ' + res.status);
  return out;
}
