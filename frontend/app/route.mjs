// Hash routes (pure): #/results, #/runs[?filters], #/runs/<key>[?filters of the list it came from], #/live,
// #/compare?a=<key>&b=<key>.

export function parseHash(hash) {
  const raw = String(hash || '').replace(/^#/, '');
  const q = raw.indexOf('?');
  const path = q < 0 ? raw : raw.slice(0, q), query = q < 0 ? '' : raw.slice(q + 1);
  const parts = path.split('/').filter(Boolean);
  if (parts[0] === 'runs' && parts.length > 1) {
    let key = '';
    try { key = decodeURIComponent(parts.slice(1).join('/')); } catch (e) { return {page: 'runs', query}; }
    return {page: 'run', key, query};
  }
  if (parts[0] === 'runs') return {page: 'runs', query};
  if (parts[0] === 'live') return {page: 'live', query};
  if (parts[0] === 'compare') return {page: 'compare', query};
  return {page: 'results', query};
}

export const runHref = (key, query = '') => '#/runs/' + encodeURIComponent(key) + (query ? '?' + query : '');
export const runsHref = (query = '') => '#/runs' + (query ? '?' + query : '');
