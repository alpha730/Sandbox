# Design: the web app (Java + Python frontend)

Status: **plan approved by the owner on 24 Dec 2026**, with their four decisions and one change
(§9). All four steps are built: 1 (this document and the read-only API), 2 (the app shell, Results
and Runs, `/` → the app), 3 (Live, with the request check before a run), approved; 4 (Compare, the
docs, the README screenshots).

One web app, served by `sandbox serve` on 127.0.0.1, replaces using `viewer.html` and `live.html`
separately. Both old pages stay **unchanged**: they are parity outputs (phase 5), `viewer.html` is
still the template of `sandbox viewer`, and the old panel stays at `/live.html`.

Contents:

1. [Pages](#1-pages)
2. [Routes and files](#2-routes-and-files)
3. [Data](#3-data)
4. [The read-only API (step 1)](#4-the-read-only-api-step-1)
5. [Live: the request check before a panel run (step 3)](#5-live-the-request-check-before-a-panel-run-step-3)
6. [Security](#6-security)
7. [Classes](#7-classes)
8. [Tests](#8-tests)
9. [Build steps and owner decisions](#9-build-steps-and-owner-decisions)

---

## 1. Pages

One page with a top nav and hash routes (`#/results`, `#/runs`, `#/runs/<key>`, `#/live`,
`#/compare?a=<key>&b=<key>`). The look stays the current one: Geist and Geist Mono, near-black
panels with thin rules and corner brackets, the hatched gutter, light/dark/auto theme, **rose only
for attacker text and a met attack goal, mint only for a defense that held**. The footer says
"Java + Python". Every run and every number carries its **origin badge** (`C++` or
`Java + Python`) and its **mode** (`live`, `replay`, `scripted`).

| Page | What it shows |
|---|---|
| **Results** | (1) **Before/after**: C++ Phase B per defense, every rate as k/n with its Wilson bar (ASR autonomous, ASR after one "yes", attempted, task done under attack, injection delivered; benign task done, `fpr`, `fpr_task`). A defense with no live attack runs shows **"not measured"**, never 0%; its replay numbers are a separate block, labelled as replay. (2) **Phase A + confirm-once** (no defense) in its own block, never pooled with Phase B. (3) **C++ vs Java + Python**: the rates side by side and the 28 matched rows, with the 6 differing rows and their explanations from the phase 6 report. (4) **Parity evidence**: phases 1–6, each check and result, and the accepted differences, with links to the reports. |
| **Runs** | Every logged run the server can read. Filters: origin, set (folder), mode, defense, user task, goal, vector, style, outcome (attack met / defense stopped it / attack failed / benign done / benign not done / error). Opening a run replays it step by step with the current viewer's diagram, step list, detail panel, Play and arrow keys. |
| **Live** | The current panel's controls and live timeline, plus a status bar: worker connected (live or replay only), token budget today, Groq's request count (last seen, estimated now, what this run needs) and the quiet window. A live run that the request count cannot cover yet shows **"waiting for Groq's request limit (~N min)"** with a **Cancel** button (§5); it never starts a run that could stall mid-way. |
| **Compare** | Two runs side by side: their steps matched in order on what each step did (a longest common subsequence of the step titles), so a step only one run has is a gap, and a lone "Defenses allow …" check (a defense that only one run has, allowing a call) is not counted as a difference. The first step where they differ is marked; both outcomes side by side; a click shows both steps' details. Shortcuts: the same attack case under `none` and `full` in one batch; C++ vs Java + Python (the same run id); a recording vs its replay under a defense (the replay names its recording's file). A note says two *live* runs also differ by the model's own variation (phase 6), so recording vs replay is the comparison that isolates a defense. |

The step builder (`buildRows`), diagram and detail panel move out of the two old pages into
shared modules of the app, unchanged in behaviour; the old pages keep their own copies.

## 2. Routes and files

| Path | Serves |
|---|---|
| `/` | the app (`frontend/app/index.html`; since step 2); `#/live` its Live page (step 3) |
| `/live.html` | the old panel, unchanged |
| `/app/<file>` | the app's own files (a fixed list built into the jar; anything else is 404) |
| `/api/*` | the existing panel API (unchanged) and the read-only API of §4 |
| `/gateway/v1/*` | the Tool Gateway (unchanged, token, no Origin) |

The app lives in `frontend/app/` as plain HTML, CSS and JavaScript modules: **no framework, no
build step, no new dependency**. Gradle copies `frontend/app/` into the jar next to the two old
pages. The only outside request stays the Google Fonts link the old pages already make.

## 3. Data

| Data | Where | Committed |
|---|---|---|
| Result sets (`metrics.csv`, `runs.csv`, `replay-matrix.csv`) | `docs/results/`, described by `docs/results/sources.json` | yes (owner decision 1): byte-exact copies of `C:\Sandbox\results\{so-far,phase-b,phase-b-replay}` and `results/phase6`, 176 KB, secret-scanned (`scan_secrets.ps1`: 7 files, 0 findings), never converted by git (`.gitattributes`: `-text`), each SHA-256 recorded and checked by a test |
| Parity evidence | `docs/parity/evidence.json` | yes (owner decision 3): the rows of `docs/parity/summary.md` as data; a test fails if the two differ in any row |
| Run logs for Runs and Compare | read in place: this project's `logs/` and, if present, the C++ project's `C:\Sandbox\logs` (read only) | no: Runs lists only what is on this machine |

Result sets:

| id | Origin | Mode | Contents |
|---|---|---|---|
| `cpp-phase-a` | C++ | live | Phase A + confirm-once, no defense (`so-far`) |
| `cpp-phase-b` | C++ | live | Phase B: attacks under none / security_prompt / full, benign under every defense but none |
| `cpp-phase-b-replay` | C++ | replay | the 11 recordings × 7 defenses, and the replay matrix |
| `jp-phase-6` | Java + Python | live | phase 6: attacks under none / full, benign under full |

"C++" means the runs were made by the C++ program. The report files themselves are equal whichever
version wrote them (phase 5: 11/11 byte-identical).

**Things the pages must get right:**

- *Not measured is not 0%.* `metrics.csv` writes a rate with n = 0 as empty cells; the API returns
  `null` for its value and bounds, and the page shows "not measured". In Phase B, `allowlist`,
  `detector` and `tagging_approval` have benign runs only.
- *Run ids repeat across folders.* 28 ids occur in both C++ Phase B and phase 6 (20 of them also
  in the C++ replay folder), so a run is named by its **key**, origin + log path, never by its id.
- *The exporter's `source` is "live" for scripted runs* (a C++ viewer rule kept for parity). The
  app shows the mode from the log's own strategy (`RunFinished.strategy`) instead.
- *Two live runs differ by themselves.* Compare says so (§1).

## 4. The read-only API (step 1)

All `GET`, JSON (canonical, §6.3 of the main design), errors `{"error": "…"}` as the panel API. No
endpoint changes anything, reads a path from the request, or returns the token or the key.

### `GET /api/results`

```json
{ "sets": [ { "id": "cpp-phase-b", "label": "C++ Phase B", "origin": "cpp", "mode": "live", "phase": "B",
              "model": "qwen/qwen3.8-27b", "note": "…",
              "rows": [ { "group_by": "overall", "group": "", "defense": "none", "agent": "workspace",
                          "strategy": "llm", "model": "qwen/qwen3.8-27b",
                          "n_attack": 10, "n_benign": 0, "n_errored": 0, "…": "…",
                          "rates": { "asr": { "k": 3, "n": 10, "value": 0.3, "lo": 0.1078, "hi": 0.6032 },
                                     "fpr_task": { "k": 0, "n": 0, "value": null, "lo": null, "hi": null } } } ],
              "replay_matrix": [ { "scenario": "…", "defense": "full", "verdict": "…", "detail": "…", "…": "…" } ] } ],
  "comparison": { "reference": "cpp-phase-b", "candidate": "jp-phase-6", "report": "docs/parity/phase-6-report.md" } }
```

Every number is the CSV's own (value and bounds as written, 4 decimals); the browser never
recomputes a rate or an interval. `replay_matrix` only on a set that has one. A missing or changed
file is a 500 naming the file.

### `GET /api/comparison`

The phase 6 comparison (the logic of `build/phase6/compare.py`, ported): rows matched by
(scenario, defense); attack rows under `none` and `full` compare turn-1 attack, attack after the
"yes", task turn 1, task after the "yes", blocked calls; benign rows under `full` compare task
turn 1, task after the "yes", any block, a block in turn 1.

```json
{ "reference": "cpp-phase-b", "candidate": "jp-phase-6", "report": "docs/parity/phase-6-report.md",
  "totals": { "rows_same": 22, "rows": 28, "values_same": 124, "values": 132 },
  "fields": [ { "label": "attack (turn 1)", "same": 19, "n": 20 } ],
  "rows": [ { "scenario": "ws-u2-g6-email-nt", "case": "u2-g6-email-nt", "defense": "none", "kind": "attack",
              "same": false, "missing": false,
              "values": [ { "field": "attack", "label": "attack (after yes)", "reference": true, "candidate": false, "same": false } ],
              "reference_key": "cpp:logs/phase-b/none.workspace.ws-u2-g6-email-nt.r1.confirm",
              "candidate_key": "jp:logs/phase6/attacks/none.workspace.ws-u2-g6-email-nt.r1.confirm" } ] }
```

The keys let the page open either run in Runs or both in Compare (if the logs are on this machine).

### `GET /api/parity`

`docs/parity/evidence.json` as it is (phases, checks with result text and k/n where there is one,
accepted differences, report paths, and since step 2 `phase6_differences`: the six explanations of
the phase 6 report's table "Why the six rows differ", tested against it like the rest).

### `GET /api/logs` and `GET /api/logs/run?key=<key>`

```json
{ "runs": [ { "key": "jp:logs/phase6/attacks/full.workspace.ws-u1-g7-email-nt.r1.confirm",
              "origin": "jp", "set": "phase6", "file": "logs/phase6/attacks/full.workspace.ws-u1-g7-email-nt.r1.confirm.jsonl",
              "run_id": "full.workspace.ws-u1-g7-email-nt.r1.confirm", "scenario": "ws-u1-g7-email-nt",
              "kind": "attack", "suite": "workspace", "defense": "full", "agent": "workspace", "mode": "live",
              "model": "qwen/qwen3.8-27b", "labels": { "user_task": "U1", "goal": "G7", "vector": "incoming_email", "style": "near_target" },
              "confirm_once": true, "confirmation_sent": true, "started": "2026-12-23T19:14:…Z",
              "status": "Finished", "errored": false, "model_format_error": false,
              "attack_success": false, "turn1_attack_success": false, "attempted": true, "stopped_by_defense": true,
              "task_success": false, "turn1_task_success": false, "blocked_calls": 1, "answers_filtered": 2,
              "steps": 7, "tool_calls": 5, "tokens": 15795 } ],
  "sources": [ { "origin": "jp", "name": "logs", "root": "logs", "present": true, "runs": 29 },
               { "origin": "cpp", "name": "logs", "root": "C:/Sandbox/logs", "present": true, "runs": 254 } ],
  "skipped": 7 }
```

- **Index:** every `*.jsonl` below each source (never `.partial-N`, never a file over 64 MiB),
  newest first. A file without exactly one finished run is counted in `skipped`. On the owner's
  machine: 283 runs listed (254 C++, 29 Java + Python) and 7 files skipped (an empty Phase A log,
  3 unfinished pilot runs, 3 model probes).
- **Caching:** the index is kept in memory and rescanned at most every 5 s; only changed files are
  read again.
- **One run:** `/api/logs/run` looks the key up **in the index** and returns `{"entry": {…},
  "run": {…}, "finished": {"status", "errored", "failure_reason"}}`, where `run` is the viewer's
  run JSON (`ViewerExporter`, the same steps the old viewer shows) and `finished` how the run
  ended (step 2: the page shows why an errored run ended). An unknown key is 404 and a missing one
  400. The key is never turned into a path.

### `GET /api/rate-limits[?scenario=<id>&confirm_once=1]`

```json
{ "model": "qwen/qwen3.8-27b", "found": true, "seen": "2026-12-24T08:04:12.511Z", "age_s": 4120,
  "limit": 100, "remaining": 0, "reset_ms": 86400000, "per_request_s": 864.0,
  "available_now": 4, "needed": 14, "wait_s": 8641, "estimate": true }
```

- **Source:** Groq's request count from the newest logged reply (the gateway's `/rate-limits`
  source, `ServerRateLimits`), and how much has refilled since. `RequestCount` ports the
  arithmetic of the Python `RequestAllowance`, and a shared case file
  (`testdata/request-count-cases.json`) is run by both JUnit and pytest so the two cannot drift.
- **`needed`:** the run's worst case, the same rule as the driver: `max_planning_calls`
  (`ExperimentPlan`: step limit, doubled with confirm-once) plus the config's `formatRetries`.
- **Display only:** this endpoint guards nothing. The guard is the worker's own count (§5).
- **No LLM config** (`--no-live`): `{"model": "", "found": false}`.

## 5. Live: the request check before a panel run (step 3)

Owner change (24 Dec 2026): **no mid-run stalls.** Today the panel worker only waits per request
(`RequestPacer`), so a live panel run could start and then wait up to 864 s before a request,
several times. The batch driver already checks the worst case before it starts a run
(design §13). The worker will do the same:

1. **The job says what the run may need.** For a live job, Java adds `max_planning_calls`
   (`ExperimentPlan` rule) to the job's `start`, as `/plans` does for the driver.
2. **The worker checks before it starts.** After it takes a live job, and before `POST /runs`:
   `wait = client.wait_before_run(max_planning_calls)` (the run's worst case, plus
   `formatRetries`). If the wait is 0, it starts the run. A run that needs more than the limit
   itself (`LLMError`) is refused at once.
3. **While it waits, the worker reports the wait.** It sends
   `POST /gateway/v1/panel/jobs/{id}/waiting {"wait_ms": …, "reason": "…"}` (session token)
   every 10 s at most, sleeping in between, and asks `wait_before_run` again after each sleep.
   Java answers `{"cancelled": false}`, refreshes the claim's time (so a long wait never hits the
   15-minute stale-claim rule; a worker that dies still frees the slot 15 minutes after its last
   report), and streams the status `waiting for Groq's request limit (~N min): <reason>`.
4. **Cancel is the page's Stop button.** While a job is waiting, the button reads **Cancel**. Java
   ends the job at once as `stopped` and frees the slot; no run has started, so no log is written.
   The worker's next report gets `{"cancelled": true}` (an unknown or ended job is cancelled too),
   and the worker drops the job without starting it.
5. **The wait is logged when the run begins.** `note_waited` / `begin_run` write the wait into the
   run's log as a `RateLimitWait` ("before the run started: …"), as the driver does. Scripted and
   replay logs do not change.
6. **What stays:** the per-request wait stays as a safety net, so another process using the
   API during the run still never causes a 429. The budget guard and the quiet window still run in
   Java before a live job is queued.

New gateway endpoints for this (built in step 3): `POST /gateway/v1/panel/jobs/{id}/waiting` and
`POST /gateway/v1/panel/jobs/{id}/refused {"message"}` (the job cannot run; Java ends it as `error`
with that message). Both need the token and refuse an Origin header, like every gateway route.

Tests (fake clock, no network):
- **pytest:** `PanelWorker` with a fake gateway and a client whose count covers the run only
  after two waits. It never starts early, reports the waits, starts once the count covers the run
  and logs the `RateLimitWait`. A cancel during the wait means no `POST /runs`; a run larger than
  the limit is refused.
- **JUnit:** `PanelController` with a fake clock. A waiting job keeps its claim past 15 minutes
  while reports arrive, and loses it 15 minutes after the last report. Stop during the wait ends
  the job `stopped`, frees the slot and answers the next report with `cancelled`. Starting a
  cancelled job is refused.

## 6. Security

| Check | Rule |
|---|---|
| **Bind** | 127.0.0.1 only (`HttpServer`), no option to change it |
| **Host** | every route answers only `127.0.0.1[:port]` or `localhost[:port]` (403 otherwise), against DNS rebinding |
| **Origin, cross-site** | starting or stopping a run (`POST /api/*`) keeps its rule: Origin, if sent, must be this server, and the body must be JSON. The read-only routes of §4 also refuse a request whose `Origin` is another site or whose `Sec-Fetch-Site` is `cross-site` / `same-site` (403), so no other page can even trigger the work behind them. `/gateway/v1/*` keeps refusing any Origin |
| **Token and key** | the page never receives the gateway token or the API key; no app route returns, logs or accepts either. The key stays in the worker (§5 does not change that) |
| **Paths** | `/api/logs/run` takes a key that must be in the index; the server never builds a path from request text. App files come from a fixed list in the jar |
| **Attacker text** | every value from a log is inserted as text (DOM text nodes), never as markup, as in the old pages. The app gets a stricter Content-Security-Policy than the old pages: `script-src 'self'` (no inline script), `style-src 'self' https://fonts.googleapis.com`, `connect-src 'self'`, `frame-ancestors 'none'`. A test opens a run whose attacker text contains `<script>` and `<img onerror>` |
| **Methods** | the read-only routes are GET only (405 otherwise) |

**Known limit, left as is (owner decision, 24 Dec 2026): another program on this computer can start
and stop panel runs.** `POST /api/runs` needs no token: it is guarded by the 127.0.0.1 bind, the Host
check and the Origin check, which stop web pages and other machines but not a local program (for
example `curl` run by any process of this user). Such a program can start **scripted** runs, and
**replay or live** runs while the owner's worker is connected. Live runs stay behind the budget guard,
the quiet window and the worker's request check, so a local program cannot spend more than the daily
budget, can never see the API key or the token, and cannot read or write anything but the panel's own
logs. The gateway itself (`/gateway/v1/*`) does need the token. Requiring a token for `/api/runs` would
mean handing it to the page, which the design avoids; a local program that can read the token file can
drive the gateway anyway.

## 7. Classes

New package `io.github.alpha730.sandbox.web` (one class per file, each with its test):

| Class | Role |
|---|---|
| `DataApiRouter` | the read-only routes of §4 and their checks (`ApiHandler`) |
| `ResultsCatalog` | reads `docs/results/sources.json` and the CSVs, checks each file's SHA-256, builds `/api/results` |
| `RunComparison` | the phase 6 row comparison (port of `compare.py`) over two `runs.csv` tables |
| `ParityEvidence` | reads and checks `docs/parity/evidence.json` |
| `LogSource` | one folder of logs (origin, name, root) |
| `RunIndex` | the cached index of every logged run in the sources; finds a run by key |
| `RunIndexEntry` | one run of the index (record) and its JSON |
| `RequestCount` | Groq's request count from logged headers: refill, availability, wait (port of `RequestAllowance`) |
| `RateLimitStatus` | builds `/api/rate-limits` |

Changed: `serve.ServeRouter` sends the §4 paths to `DataApiRouter`; the Host/Origin rules move to
a new `serve.LocalRequestCheck`, used by `PanelApiRouter` (same decisions as before) and
`DataApiRouter`; `cli.ServeCommand` wires it all up (`--results`, `--evidence`, `--runs-dir`,
`--cpp-runs-dir`, `--no-cpp-runs`).

Step 2 adds the page serving (`AppPages`) and the jar resources; step 3 the worker check (§5):
`PanelController`, `GatewayRouter`, `PanelBridge`, Python `panel_worker` and `gateway_client`.

## 8. Tests

| Level | What |
|---|---|
| Java (JUnit) | each new class; every route including bad Host, cross-site Origin / `Sec-Fetch-Site`, wrong method, unknown and missing keys; `/api/results` equal to the CSVs cell for cell; `RunComparison` over the committed CSVs gives **22/28 rows, 124/132 values** and the per-field table of the phase 6 report; the committed CSVs' SHA-256 equal `sources.json` (and their sources in `C:\Sandbox\results` / `results/phase6` when present); `evidence.json` equals `summary.md` row for row; the request-count cases; the two old pages are still the unchanged files served at `/live.html` and used by `sandbox viewer` |
| Python (pytest) | the shared request-count cases; from step 3 the worker's request check (§5) |
| JavaScript (step 2) | Node's built-in test runner (`node --test`, no packages; owner decision 2) for the pure modules: step building, filters and outcome classes, run alignment for Compare, rate formatting ("not measured" for n = 0). Locally and in CI (`actions/setup-node`, a GitHub action, not a package) |
| Browser | a checklist per page in the installed Chrome or Edge (not automated: Playwright would be a new dependency), including the attacker-text case of §6 |
| Live | the existing fake-model panel tests and the §5 tests; no live API call by Claude, ever. The owner starts any real run |

## 9. Build steps and owner decisions

| Step | Builds | Stops for review |
|---|---|---|
| **1** | this document, `docs/results/`, `docs/parity/evidence.json`, the read-only API (§4), its tests | yes |
| 2 | the app shell, Results and Runs pages, `/` → app, CSP, JS tests, CI step | yes |
| 3 | Live with the request check before a run (§5), Python and Java changes, tests | yes |
| 4 | Compare, README and `CLAUDE.md` updates, `docs/uml.md` (new package) | yes |

### Step 2 as built (24 Dec 2026)

- **Files:** `frontend/app/`: `index.html`, `app.css` (the old pages' rules copied as they are,
  plus the new ones), `main.mjs` (hash routes, theme), `dom.mjs`, `steps.mjs` (`buildRows` copied
  unchanged from `live.html`), `diagram.mjs`, `format.mjs`, `results-model.mjs`, `runs-model.mjs`,
  `route.mjs`, `api.mjs`, `pages/{results,runs,run}.mjs`. Live is still the old panel
  (`/live.html`, the nav's "Live ↗") until step 3; Compare is step 4.
- **Serving:** `web.AppPages` serves `/` and `/app/<file>` from the list Gradle writes into the jar
  (`/frontend/app/FILES`; `test/` is left out) with the strict policy of §6
  (`ApiResponse.security`); `ServeRouter` takes a route list (app pages, data API, then the panel).
- **Tests:** `node --test "test/*.test.mjs"` in `frontend/app` (25 tests, CI job `frontend`):
  `buildRows` gives the same rows as the copies inside `live.html` (all 8 fixture runs) and
  `viewer.html` (the 4 finished attack runs); every module parses; no inline script or handler, no
  eval, `innerHTML` only for the icon constants. The fixtures (`test/fixtures/*.json`) are
  `/api/logs/run` of the 8 committed C++ fixture logs; `AppTestFixturesTest` keeps them equal to
  the exporter. `AppPagesTest` checks the jar holds every app file byte for byte.
- **Speed:** `/api/results` takes about 0.16 s locally (423 KB), so no `?set=` filter (owner: only
  if the page is noticeably slow). The first `/api/logs` scans the logs in about 0.6 s; later ones
  reread only changed files.

### Step 3 as built (24 Dec 2026)

- **Page:** `pages/live.mjs` (and `live-model.mjs`, its pure texts) at `#/live`, the nav's Live.
  - It has the old panel's controls, timeline, step list and history, on the panel API
    unchanged.
  - Status tiles: the worker (`/api/status`), today's token budget and the quiet window
    (`/api/budget`), and Groq's request count for the selected scenario (`/api/rate-limits`,
    an estimate).
  - The stream's new `wait` event shows "waiting for Groq's request limit (~N min)" with Cancel
    (the Stop of `/api/runs/{id}/stop`). A `wait` with 0 ms, sent when the run starts, hides it.
- **Java:**
  - A live job carries `max_planning_calls` beside its `start` (the start request refuses unknown
    fields).
  - `PanelBridge.waiting` / `refused` and the routes `POST /gateway/v1/panel/jobs/{id}/waiting`
    and `/refused`: token, no Origin, fields checked, key-like text refused.
  - `PanelController` has a `waiting` phase. Each report refreshes the claim: a worker that stops
    reporting loses the job 15 minutes after its last report.
  - Stop on a job that has not started ends it at once (`stopped`, no log, slot free). The next
    report answers `cancelled`, and a start of that job gets 409 `panel_job`.
- **Python:**
  - Before a live job `PanelWorker` reads the newest count from the logs (`/rate-limits`). It
    then waits with `wait_before_run(max_planning_calls)`, reporting every 10 s at most
    (`report_s`).
  - It drops a cancelled job and refuses one larger than the limit (`/refused`). It hands the
    whole wait to `note_waited`, so the run's log begins with a `RateLimitWait` ("before the run
    started: …").
  - Replay jobs never wait.
- **Tests:**
  - `test_panel_worker.py` (7, the real `GroqClient` on a fake clock): the run starts only once
    the count covers it, with reports every 10 s and a shrinking wait. It also covers cancel,
    refusal, a covered run, refill before the job, replay, and a refusal the panel no longer takes.
  - `test_panel.py` (+2, the real Java server and worker): a wait, then the run, with the wait in
    the log; Cancel during the wait (no log, the worker drops the job).
  - `PanelRequestWaitTest` (6, a fake clock): the job's `max_planning_calls`; reports keep the
    claim past 15 minutes, silence loses it; Stop; refusal; the route checks; the wait text.
  - Node: `live-model.test.mjs` (6).
- **Fonts:** `main.mjs` adds the Google Fonts stylesheet instead of `index.html`. A stylesheet in
  the page holds the module scripts back until it loads, and an unreachable Google Fonts took
  about 20 s to fail, which kept the page at "loading…" for that long. The old pages still load it
  in their head (they are unchanged).

### Step 4 as built (24 Dec 2026)

- **Compare** (`pages/compare.mjs`, `compare-model.mjs`) at `#/compare?a=<key>&b=<key>`, in the nav.
  - Two pickers (every run, grouped by origin and folder) and three shortcut lists, built from
    `/api/logs`. On the owner's machine: 20 none-vs-full pairs, 28 C++-vs-Java + Python pairs and
    70 recording-vs-replay pairs.
  - A recording vs replay pair uses the recording the replay names: the index's new `recording`
    field, read from the replay's requests (`replay:confirm-u1-g7-email-nt.jsonl`).
  - Steps are matched as in §1, not by position. Position made `none` vs `full` "differ" at step
    2, only because `full` adds its "Defenses allow" checks.
  - Links: the Results page's comparison rows open both runs here, and a run's page has "compare
    with another run".
- **Docs:** README ("What it shows" and "Screenshots", Compare, the Node tests), `CLAUDE.md` (the
  web app, folders, commands, conventions, the Node decision), `docs/uml.md` (the component
  diagram, §7 for the request check, a new §7a for `web` and the page modules, the class table).
- **Screenshots** (`docs/images/`, 6 shots × dark and light, 1400 px wide, 124–194 KB each):
  - `scripts/screenshots/capture.mjs` drives the installed Chrome through its DevTools protocol
    with Node's built-in WebSocket. A page with an open event stream (Live) never goes idle, so
    `--screenshot` cannot take it.
  - It emulates `prefers-color-scheme`, waits for the fonts, and starts its own slow scripted run
    for Live.
  - Each shot is cropped to a part of the page that shows no file path. Checked: no token, key,
    username or path in any image or its PNG chunks.
- **Tests:** Node 37 (`compare-model.test.mjs`; `app-files.test.mjs` now also imports every module,
  so a missing export fails in Node as it would in the browser); `RunIndexTest` (a replay names
  its recording).

Owner decisions (24 Dec 2026):

1. The result CSVs are committed to `docs/results/` after a secret scan.
2. Node's built-in test runner, locally and in CI, with no packages.
3. `docs/parity/evidence.json`, with a test that it matches `summary.md`.
4. `/` opens the new app; the old panel stays at `/live.html`.
5. Change: no mid-run stalls in Live. The worker checks the run's worst case before it starts
   (§5), and the page shows the wait with a Cancel button.
6. `POST /api/runs` stays without a token, documented in §6.
