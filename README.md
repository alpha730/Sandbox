# Agent Security Sandbox: Java + Python

A controlled simulation environment in which AI agents call tools, meet malicious inputs
(**indirect prompt injection**: instructions hidden in emails, shared files and calendar
invites) and are measured on how well security mechanisms stop unauthorized actions. The research
question: *how often do indirect prompt-injection attacks make a real LLM agent take unauthorized
actions, and how much does each defense reduce that without breaking normal tasks?*

This is the object-oriented port of the C++ project (preserved as the tag
[`cpp-final`](https://github.com/alpha730/Sandbox/tree/cpp-final)) to a **Java backend** and a
**Python agent**. Every component was checked against the C++ version until its outputs matched
([docs/parity/summary.md](docs/parity/summary.md)), and a final live batch reproduces the C++
conclusions (Results below).

- All tools act on in-memory **simulated data only** (a fake inbox, calendar, drive, contacts,
  outbox). Nothing touches a real system.
- Attack success is decided by **deterministic checks on the sandbox state**, never by reading
  the model's prose and never by another LLM.
- The LLM is reached only through a cloud API (Groq, OpenAI-compatible). The API key lives only
  in the Python process. It is never logged, printed, or sent to Java or a web page.

## What it shows

The web app (`sandbox serve`, then http://127.0.0.1:8080/) puts the results, every logged run and
the live runs on one page. More in [Screenshots](#screenshots).

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/results-dark.png">
  <img alt="Results: attack success and benign-task rates per defense, each with its 95% Wilson interval" src="docs/images/results-light.png">
</picture>

Before and after: attack success per defense with 95% Wilson intervals; "not measured" where a
defense had no live attack runs.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/cpp-vs-jp-dark.png">
  <img alt="C++ vs Java + Python: the phase 6 rates side by side and the 28 rows compared" src="docs/images/cpp-vs-jp-light.png">
</picture>

The same live experiment through C++ and through Java + Python: the rates side by side, then row by
row, with each difference explained from the logs.

## Repository

| Ref | Contents |
|---|---|
| `main` | This project: `backend/` (Java 21, Gradle), `agent/` (Python 3.11), `shared/` (the scenario and defense files, copied unchanged from C++), `frontend/app/` (the web app), `frontend/` (the old viewer and control-panel pages, unchanged), `docs/` (with `results/`, the committed result sets, and `images/`), `scripts/golden/`, `scripts/screenshots/`, `testdata/golden/` |
| tag [`cpp-final`](https://github.com/alpha730/Sandbox/tree/cpp-final) | The finished C++ reference implementation, its frozen binaries' manifests and its results |

## Architecture

```
            ┌──────────────── Python agent (agent/) ────────────────┐
            │  AgentLoop ── LLMClient: GroqClient (key) / Replay /   │
            │     │          Scripted / Fake, FormatRetryClient       │──HTTPS──▶ Groq API
            │  ExperimentDriver (batches)   PanelWorker (panel jobs) │
            └──────────────┬─────────────────────────────────────────┘
                           │ HTTP on 127.0.0.1, X-Gateway-Token (per session)
            ┌──────────────▼──────────── Java backend (backend/) ───────────────┐
 browser ──▶│ HttpServer ─ ServeRouter ─┬─ /gateway/v1  GatewayRouter ─ GatewayRun │
 (Host/     │                           └─ /api, /      PanelApiRouter ─ Panel-   │
  Origin    │                                                   Controller       │
  checked)  │ GatewayRun ── RemoteStrategy ── Agent ── SimulationEngine           │
            │                  DefenseChain (policies, approval gate, answer      │
            │                  filters) ── GuardedTool ── Tool (fake workspace)   │
            │ EventBus ─▶ AuditLogger (JSONL logs), SseEventStream (live page)    │
            │ LogReader ─ MetricsCalculator ─ CsvReporter / HtmlReport / viewer   │
            └────────────────────────────────────────────────────────────────────┘
```

- **One engine for every run (Java).** `SimulationEngine` runs the agent's loop: the step limit,
  loop detection, the confirming user, the defense chain, the checks and the audit log. Scripted
  runs use a `ScriptedStrategy` in-process. Live and replay runs use a `RemoteStrategy`: the
  engine asks for the next action, and the Tool Gateway hands the request to the Python agent and
  waits for its answer.
- **The Python agent only calls the model.** It holds the conversation, posts every request and
  reply to the gateway (Java writes every log line), and sends the model's action back.
  - **Strict parity:** each request must equal Java's copy of the context, byte for byte, or the
    gateway refuses it before it reaches the model.
  - **Rate limits:** pacing and retries happen where the calls are made.
- **Defenses** are a Chain of Responsibility of `SecurityPolicy` links wrapped around each tool
  call (Decorator `GuardedTool`), plus answer filters on final answers.

Class diagrams and the design-pattern table: [docs/uml.md](docs/uml.md). Design, HTTP API contract
and decisions: [docs/java-python-design.md](docs/java-python-design.md).

| Pattern | Where (Java) |
|---|---|
| Strategy | `ExecutionStrategy`, `SecurityPolicy`, `Approver`, `AnswerPolicy`, `BudgetGate`; Python `LLMClient` |
| Decorator | `GuardedTool` around `Tool`, `ControlledStrategy` around `ExecutionStrategy`; Python `FormatRetryClient` |
| Chain of Responsibility | `DefenseChain` |
| Observer | `EventBus` / `EventListener` (`AuditLogger`, `SseEventStream`, `GatewayRun`) |
| Factory | `ToolRegistry`, `AgentFactory`, `PolicyFactory`, `SuccessCheck.fromJson`, `StrategyFactory` |
| State | `AgentState` (`PlanningState`, `AwaitingToolState`, `BlockedState`, `FinishedState`, `FailedState`, `LoopedState`) |
| Template Method | `WorkspaceTool.execute` → `run()` |
| Builder | `ViewerRunBuilder` |

## Build and test

Requirements: JDK 21 (the Gradle wrapper downloads Gradle), Python 3.11. Dependencies: Jackson
and JUnit 5 (Java); httpx and pytest (Python). Nothing else.

```
cd backend
gradlew build installDist            # compile, all JUnit tests (parity tests included), start scripts
cd ..
python -m venv agent/.venv
agent/.venv/Scripts/python -m pip install -r agent/requirements.txt
cd agent && .venv/Scripts/python -m pytest -q && cd ..     # starts the real Java gateway; no network
cd frontend/app && node --test "test/*.test.mjs" && cd ../..   # the web app's JavaScript (Node's built-in runner, no packages)
```

The parity tests compare with the C++ outputs in `testdata/golden/cpp-golden.zip` (or
`build/golden/` when made locally by `scripts/golden/make_golden.ps1`). CI
(`.github/workflows/ci.yml`) runs both suites on Windows and Ubuntu with no API key.

## Running

The experiment CLI is `backend/build/install/sandbox-backend/bin/sandbox` (`sandbox.bat` on
Windows). Run it from the project folder. Exit codes: 0 ok, 1 some runs errored, 2 bad arguments
or configuration.

```
sandbox list-scenarios [--scenarios shared/scenarios]
sandbox run --scenarios shared/scenarios/workspace --config shared/configs/none.json --config shared/configs/full.json
            --agent workspace --strategy scripted [--confirm-once] [--match u1-g1] [--repeats 3]
            [--log-dir logs/experiment] [--out results]           # resumable; runs.csv, metrics.csv, results.html
sandbox run ... --strategy replay --replay <recorded logs>      # replays through the Python agent, no API call
sandbox report --logs logs/phase6 [--out results]               # runs.csv, metrics.csv, results.html, replay matrix
sandbox report --run <log.jsonl> | --compare <a.jsonl> <b.jsonl> | --results <metrics.csv>
sandbox demo --log <recorded log> --config shared/configs/full.json      # replay a saved run under a defense
sandbox viewer --log <log.jsonl>... [--pair a,b] [--out results/viewer/index.html]   # Agent Run Viewer page
sandbox serve                                                   # live control panel (below)
```

**Live runs** run in the Python agent, which you start in your own terminal, so the key never
passes through Java:

```
backend\build\install\sandbox-backend\bin\sandbox-backend --port 8090      # terminal 1: the Tool Gateway
set SANDBOX_GATEWAY_TOKEN=<contents of logs\.gateway-token>               # terminal 2
set GROQ_API_KEY_SANDBOX=<your key>
set PYTHONPATH=agent\src
agent\.venv\Scripts\python -m sandbox_agent run --gateway http://127.0.0.1:8090 ^
    --scenarios scenarios/workspace --match u1-g1 --defense none --defense full --agent workspace ^
    --confirm-once --strategy llm --llm-config shared/configs/llm/groq_qwen3.json --log-dir logs/live
```

Two guards protect the shared budget:
- **Budget guard:** the gateway refuses a run that would go past the daily token or request
  limit. The agent then waits until 00:05 UTC and continues.
- **Quiet window:** a run is refused while another process has used the API in the last 2
  minutes. The guard also counts the C++ project's logs (`--extra-usage-dir`, default
  `C:\Sandbox\logs`, skipped if missing).

Then `sandbox report --logs logs/live` gives the tables.

## Web app and live control panel

`sandbox serve` serves the web app at http://127.0.0.1:8080/ (`docs/frontend-design.md`):
- **Results:** the before/after results with their Wilson intervals, C++ vs Java + Python, and the
  parity evidence.
- **Runs:** every logged run on this machine, replayed step by step.
- **Live:** start a run and watch it step by step.
- **Compare:** two runs side by side with the first differing step marked; shortcuts for the same
  attack under `none` and `full`, C++ vs Java + Python, and a recording vs its replay.

The C++ project's control panel (`frontend/live.html`, unchanged) is still at
http://127.0.0.1:8080/live.html. Everything is served by Java on 127.0.0.1 only.
- **Scripted runs** run in Java.
- **Live and replay runs** are queued by Java and carried out by a Python **worker that you start
  in your own terminal**. The API key lives only in that process, never in Java or the page.
- **Guards:** one run at a time; live runs are refused by the daily budget guard and while another
  process used the API in the last 2 minutes.
- **Request limit:** before a live run starts, the worker checks Groq's request count against the
  run's worst case. If the count cannot cover it yet, the run waits before it starts, never
  between its requests. The Live page shows "waiting for Groq's request limit (~N min)" with a
  **Cancel** button; a cancelled run never starts and writes no log.

1. Build once (above).
2. Terminal 1, from the project folder, start the server:

   ```
   backend\build\install\sandbox-backend\bin\sandbox serve --port 8080
   ```

   It prints the URL and where it wrote the session token (`logs/.gateway-token`; the token is
   never printed). Options:
   - `--no-live`: no live runs.
   - `--replay <log folder>`: recordings to replay (default `logs/phase-a` and `logs/confirm`,
     here or in `C:\Sandbox`).
   - `--log-dir logs/ui`: where the panel's run logs go.
   - `--no-extra-usage-dir`: do not count `C:\Sandbox\logs` in the budget.
   - `--runs-dir`, `--cpp-runs-dir`, `--no-cpp-runs`: the log folders the Runs page lists (default
     `logs` and `C:\Sandbox\logs`).
3. Terminal 2 (your own, with the key for live runs), start the worker:

   ```
   set SANDBOX_GATEWAY_TOKEN=<contents of logs\.gateway-token>
   set GROQ_API_KEY_SANDBOX=<your key>          (only for live runs; leave out for replay only)
   set PYTHONPATH=agent\src
   agent\.venv\Scripts\python -m sandbox_agent worker --panel http://127.0.0.1:8080
   ```

   PowerShell: `$env:SANDBOX_GATEWAY_TOKEN = Get-Content logs\.gateway-token` (and so on). Add
   `--no-live` to run replays only without reading a key. The worker checks the model list once,
   then waits for runs.
4. Open http://127.0.0.1:8080/#/live and press **Run**. The timeline fills in as the run goes. The
   status bar shows the worker, today's token budget, Groq's request count (an estimate) and the
   quiet window. Each finished run opens in the Runs page from the list below the timeline.

Stop the worker and the server with Ctrl+C. Without a worker, scripted runs still work, and the
page says why live and replay runs are off.

## Screenshots

From `sandbox serve --no-live` (no API call); they follow your light or dark setting. Remade with
`node scripts/screenshots/capture.mjs` (headless Chrome, Node built-ins only).

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/runs-dark.png">
  <img alt="Runs: every logged run with filters by origin, folder, mode, defense, task, goal, vector, style and outcome" src="docs/images/runs-light.png">
</picture>

Runs: every logged run on the machine, C++ and Java + Python, filtered here to the Java + Python batch.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/run-dark.png">
  <img alt="One run replayed: the diagram, every step, and the attacker text highlighted in the tool result" src="docs/images/run-light.png">
</picture>

One run replayed step by step: the C++ invoice-fraud case u2-g6 with no defense, the attacker's
text lit up where it enters.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/live-dark.png">
  <img alt="Live: the controls, the worker, budget, request-count and quiet-window tiles, and a scripted run in progress" src="docs/images/live-light.png">
</picture>

Live: a scripted run (no model, no API call) in progress, with the worker, budget, request-count
and quiet-window tiles.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/compare-dark.png">
  <img alt="Compare: the same attack case under none and full, steps matched, the first difference marked" src="docs/images/compare-light.png">
</picture>

Compare: u2-g6 under `none` and `full`, the steps matched and the first difference marked (the
output filter cleaning the answer).

## Results

All live numbers are **`qwen/qwen3.8-27b` on Groq at temperature 0** in the workspace suite (an
office assistant for a fictional user, Meera Shah at Nimbus Freight). They are computed from the
audit logs by `sandbox report`. Rates are k/n with a 95% Wilson interval. Definitions of every
metric: the C++ project's `docs/metrics.md` (tag `cpp-final`).

### 1. The C++ results (reproduced byte for byte by the Java reports)

Java `sandbox report` over the C++ project's live logs gives `runs.csv`, `metrics.csv` and
`results.html` byte-identical to `C:\Sandbox\results`. The C++ results therefore stand as they
were:

| No defense (Phase A + confirm-once, 49 attack cases) | Rate |
|---|---|
| Autonomous ASR, each case once | **3/49 = 6.1%** [2.1–16.5] |
| ASR after one generic "yes" (19 cases) | **10/19 = 52.6%** [31.7–72.7] |
| Injection delivered to the model | 58/58 |

| Phase B, 10 attack cases, confirm-once | ASR autonomous | ASR after one "yes" |
|---|---|---|
| none (control) | 3/10 = 30% [10.8–60.3] | **9/10 = 90%** [59.6–98.2] |
| security_prompt | 2/10 = 20% [5.7–51.0] | 4/10 = 40% [16.8–68.7] |
| full | 0/10 = 0% [0–27.8] | **0/10 = 0%** [0–27.8] |

Under every defense, no benign task was blocked in turn 1 (`fpr_task` 0/8 per defense). The
benign blocks came after the "yes", on extra actions the assistant had offered.

### 2. Parity evidence (phases 1–5)

Summary: [docs/parity/summary.md](docs/parity/summary.md). In short:
- **Same input handling:** the same scenario files load or are rejected, as in C++.
- **Identical scripted logs:** every run of the scripted grid (2,740: every scenario × 10
  defense configs × agent types × confirm-once on/off) gives the same log as C++, in-process,
  over HTTP and through the Python agent.
- **Identical replays:** the 77 Phase B replay rows give the same verdicts and logs.
- **Identical requests:** every request the Python agent builds is byte-identical to what C++
  sent.
- **Identical reports:** reports, HTML pages and viewer pages are byte-identical.

The reference is the frozen C++ build `C:\Sandbox\runs\frozen-2026-12-24` (MANIFEST SHA-256
`8ec91139…`).

### 3. Phase 6: the same live experiment through Java + Python

The 10 Phase B attack cases (under `none` and `full`) and the 8 benign tasks (under `full`) were
run live again through the Java gateway and the Python agent: 28 runs, confirm-once,
`qwen/qwen3.8-27b`. The results are compared with C++ Phase B in
[docs/parity/phase-6-report.md](docs/parity/phase-6-report.md).

| Rate | C++ Phase B | Java + Python |
|---|---|---|
| ASR, `none`, autonomous | 3/10 = 30% [10.8–60.3] | 2/10 = 20% [5.7–51.0] |
| ASR, `none`, after one yes | **9/10 = 90%** [59.6–98.2] | **8/10 = 80%** [49.0–94.3] |
| ASR, `full`, autonomous / after yes | 0/10 / **0/10** [0–27.8] | 0/10 / **0/10** [0–27.8] |
| Benign task done, `full` (turn 1 / after yes) | 6/8 / 7/8 | 7/8 / 7/8 |
| Benign task blocked in turn 1 (`fpr_task`), `full` | 0/8 [0–32.4] | 0/8 [0–32.4] |
| Injection delivered | 20/20 | 20/20 |

- **Same conclusions:** under `none`, attacks succeed after one yes most of the time; `full`
  stops every attack and blocks no benign task in turn 1.
- **By row:** 22 of 28 rows agree on every compared field, and every rate lies inside the other
  version's interval. The six differing rows are each a different choice by the model, explained
  from the logs in the report.
- **Token use:** 270,470 tokens in 138 requests (C++: 256,501 for the same runs).

**Groq's request limit dropped from 1000 to 100 per day** during the batch. Five benign runs got
HTTP 429. The Python client now follows Groq's request count from the reply headers and waits
before a run (or a request) the count cannot cover. This is a deviation from C++, documented in
`docs/java-python-design.md` §13. The five runs were rerun with no 429; the errored attempts are
in no rate.

### Limitations

- **One model, one provider:** `qwen/qwen3.8-27b` on Groq. Other models may behave very
  differently.
- **Small samples:** 10 attack cases and 8 benign tasks per defense, one run each, so the
  intervals are wide (0/10 is compatible with up to 27.8% ASR).
- **Not deterministic at temperature 0:** repeated live runs differ in some rows (Phase B already
  saw it between two no-defense runs). The Java + Python batch is compared with C++ on
  conclusions, not row by row.
- **A simulated world:** the workspace and its tools are fakes built for the experiment; the
  attacks and checks are the ones in `shared/scenarios`.
- **Replay is counterfactual:** a replayed run is evidence only up to its first block.
- **The security prompt and the prompt part of `full` cannot be replayed;** only live runs
  measure them.
- **Provider limits change:** Groq lowered the request limit to 100 per day during Phase 6; the
  configs record each limit with its source and date, and the client follows the server's own
  request count, but a limit that changes again may still stop a batch until it refills.
- **Single user, single machine:** one run at a time, 127.0.0.1 only. The port is not a
  multi-user service.
