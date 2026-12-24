// Test helpers: a fake element factory (plain objects instead of DOM nodes) and the fixtures.
import {readFileSync, readdirSync} from 'node:fs';
import {dirname, join} from 'node:path';
import {fileURLToPath} from 'node:url';
import {makeHelpers} from '../dom.mjs';

export const APP = join(dirname(fileURLToPath(import.meta.url)), '..');
export const ROOT = join(APP, '..', '..');

/** h(tag, cls, ...kids) as a plain object; strings stay strings (as text nodes do). */
export function fakeH(tag, cls, ...kids) {
  return {tag, cls, kids: kids.flat(Infinity).filter(k => k !== null && k !== undefined && k !== false).map(k => typeof k === 'object' ? k : String(k))};
}
export const fakeUi = () => makeHelpers(fakeH);

/** The viewer run JSON of the 8 committed C++ fixture logs ({run, finished}), by file name. */
export function fixtures() {
  const dir = join(APP, 'test', 'fixtures');
  return readdirSync(dir).filter(f => f.endsWith('.json')).sort().map(f => ({name: f, ...JSON.parse(readFileSync(join(dir, f), 'utf8'))}));
}

/** The run as the Runs page prepares it (run.mjs): how it ended, from the log's RunFinished. */
export function prepared(fx) {
  const run = structuredClone(fx.run);
  run.endStatus = fx.finished.status;
  run.failure = fx.finished.errored ? fx.finished.failure_reason : '';
  return run;
}
