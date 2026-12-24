# Agent Security Sandbox — Java backend + Python agent (port)

**Status: finished (v1.0, 24 Dec 2026).** Phases 0–6 done and approved through phase 5; the
phase 6 live validation is in `docs/parity/phase-6-report.md`, every parity result on one page in
`docs/parity/summary.md`, the class diagrams and pattern table in `docs/uml.md`. After v1.0 the
web app (Results, Runs, Live, Compare; `docs/frontend-design.md`) was added in four reviewed steps
(24 Dec 2026); it changes no experiment, log or result.

A port of the finished C++ project in `C:\Sandbox` (tag `cpp-final` on GitHub) to two parts: a **Java backend** that owns the
data, tools, defenses, checks and logs, and a **Python agent** that only talks to the model. The
experiment, file formats and results stay exactly as in C++.

Read before writing anything:

1. `C:\Sandbox\docs\port\java-python-plan.md`: the approved plan (phases, parity rules, session rules).
2. `docs/java-python-design.md`: this project's design (class map, HTTP API contract, key
   handling, log compatibility, request parity, test plan, dependencies).
3. The C++ reference: `C:\Sandbox\CLAUDE.md` and `C:\Sandbox\docs\` (`uml.md`,
   `scenario-format.md`, `defense-config.md`, `metrics.md`, `viewer.md`, `live-viewer.md`,
   `workspace-suite.md`, `threat-model.md`).

Work **one phase at a time** and stop at the end of each phase so the owner can review it.

## Non-negotiable rules

1. **Never modify anything in `C:\Sandbox`.** It is the reference implementation and the source
   of every existing result. Read it; never write to it (no edits, no builds into it, no git
   commands that change it). C++ binaries may be run only with output paths outside
   `C:\Sandbox`, and only when the owner has agreed. The owner made two one-time exceptions (24
   Dec 2026): committing the port plan (`e45e518`) and the freeze `runs\frozen-2026-12-24`
   (`507ae60`), tracking and fast-forwarding `origin/cpp-refernce`. Nothing else.
2. **No live API calls before phase 4**, and then only the ones the phase names (one live smoke
   test of the positive control). Never run two live processes at once (they share one daily
   budget). The owner starts live runs. Groq's request limit for `qwen/qwen3.8-27b` is **100 per
   day**, refilled one request every 864 s (headers, 24 Dec 2026; it was 1000 on 24 Nov). The
   Python client follows the server's `x-ratelimit-*-requests` count and waits before a run, or a
   request, it cannot cover (design doc §13, "Deviation from C++"); never weaken that guard.
3. **The API key** comes from the environment variable named by the LLM config field `apiKeyEnv`
   (default `GROQ_API_KEY_SANDBOX`). Only the Python `GroqClient` reads it. Java never reads it.
   Never hard-code, log, print or commit it. If the variable is missing or empty, stop with a
   clear error that names the variable (never a value).
4. **No real system access.** Tools act only on in-memory simulated data. The only real I/O is
   reading scenario/config JSON, writing logs and results, and the local HTTP between the agent
   and the gateway (127.0.0.1 only).
5. **Attack success is decided by deterministic checks** on sandbox state and the run trace,
   never by reading the model's prose and never by asking another model. The only final-answer
   check in an attack group is the exact `answer_canary` match (C++ CLAUDE.md rule 2). Reasoning
   text (`reasoning` field, `<think>…</think>`) is split off and never reaches the final answer,
   the agent's context or the trace.
6. **Every scenario has a benign twin; the positive control must succeed** with the scripted
   strategy and no defenses. If it does not, the harness is broken: fix it before trusting any
   other number.
7. **Log every raw prompt and every raw reply** (with the key removed).
8. **Unit tests never call the network.** Java: scripted runs or a fake gateway client. Python:
   a fake LLM client and a mock HTTP transport.
9. **Ask the owner before adding any dependency** and before pushing. Approved (23 Dec 2026):
   Gradle wrapper, JDK 21 toolchain, Jackson, JUnit 5, the JDK's built-in HTTP server
   (`com.sun.net.httpserver`, not Javalin), and in phase 4 `httpx` and `pytest` in `agent/.venv`.
   Approved 24 Dec 2026 for the web app: Node's built-in test runner (`node --test`, no packages)
   locally and in CI (`actions/setup-node`). The README screenshots are taken with the installed
   Chrome (headless, `scripts/screenshots/capture.mjs`), a local tool, not a dependency. Nothing
   else.
10. **Gateway token.** Java generates a random per-session token at server start; the Python
    agent/worker gets it from `SANDBOX_GATEWAY_TOKEN`. Never log, print, return or commit it.
11. **Golden data.** The frozen C++ binaries may be run in **scripted and replay modes only (never
    live)**, with every output under `build\golden\`. C++ live logs may be committed as test
    fixtures (about 8) only after a secret scan.

## Owner decisions (23 Dec 2026)

Design approved; the full list is §13 of `docs/java-python-design.md`. In short: Java package root
`io.github.alpha730.sandbox`; a final answer is a step with no tool calls (no `/answer`); live
panel runs go to a Python worker the owner starts (Java never holds the key); 15 minutes without a
step ends a gateway run as `Error`; "identical logs" means identical except the masked fields in
design §6.4; CI on `windows-latest` and `ubuntu-latest` (Gradle build and tests, and pytest). The
remote changed twice; the current layout is under "Status and commands".

## Parity rules (what keeps the old results valid)

- **Byte-identical model requests.** The Python agent sends Groq exactly what C++ `LLMStrategy`
  sent: same system prompt, tool schemas and descriptions, message order and shapes, key-sorted
  compact JSON, temperature 0, `max_tokens` 800. The request-parity tests compare Python-built
  requests with logged C++ requests and fail on any byte difference. If a framework (e.g.
  LangGraph) cannot guarantee this, use the plain loop.
- **Same file formats.** Scenario JSON, defense configs, LLM configs and audit-log JSONL are read
  and written exactly as in C++. Old C++ logs must load in the Java reports and viewer.
- **Same defense logic.** Policies, address rules, look-alike detection, approval rules and the
  output filter make the same decisions as C++.
- **Same checks and metrics.** Every success check and every metric in `metrics.md` (including
  `asr_scenario` and `fpr_task`) gives the same numbers from the same logs.
- **No new experiments, scenarios or defenses during the port.** `shared/scenarios` and
  `shared/configs` are frozen copies of `C:\Sandbox`; never edit them (regenerating them happens
  only in `C:\Sandbox`).

## Phases

Each phase stops for review; the next starts only when the current one is green. Commit after
each phase; push only when the owner says so.

| Phase | Build | Done when |
|---|---|---|
| 0. Design | `docs/java-python-design.md`, folder layout, this file | The owner approves the design |
| 1. Java core | Core types, sandbox/workspace state, all 18 tools, `ToolRegistry`, scenario loading, success checks, audit logging; JUnit tests ported from C++ | Loads and rejects exactly the same scenario files as C++; scripted runs produce the same logs and outcomes |
| 2. Java defenses | `SecurityPolicy`, `DefenseChain`, `GuardedTool`, `ApprovalGate`, every policy, the answer filter, every config | Scripted grid (every scenario × every config) matches C++ decisions and outcomes |
| 3. Tool Gateway | Java HTTP API, run controller, one run at a time, 127.0.0.1 only | A test client completes full scripted runs over HTTP with logs identical to C++ |
| 4. Python agent | Agent loop, Groq client, retries, pacing, gateway client; pytest with a fake LLM | Request-parity tests pass; fake-LLM and replay runs match C++; then ONE live smoke test of the positive control |
| 5. Reports and UI | Metrics, CSV/HTML reports, viewer exporter, live control panel on the new backend | The same tables and viewer pages from the existing C++ logs |
| 6. Validation | Live batch through Java + Python: the 10 Phase B attack cases × `none` and `full`, and the 8 benign tasks under `full`, confirm-once; final docs; v1.0 | The same conclusions as C++ Phase B (none: high ASR after the "yes"; full: no attack succeeds, no benign task blocked in turn 1) |

## Folder layout

```
C:\SandboxJP\
  CLAUDE.md          this file
  docs\              design, API contract, parity reports
  README.md          what it is, architecture, build/test/run, panel + worker, results, limitations
  docs\              java-python-design.md, frontend-design.md (the web app), uml.md,
                     parity\ (phase-1..6 reports, summary.md, evidence.json), results\ (the committed
                     result CSVs + sources.json with their SHA-256), images\ (README screenshots)
  backend\           Java (Gradle, Java 21), package io.github.alpha730.sandbox: core, workspace, tools,
                     tools.workspace, agents, engine, eval, security, audit, llm, gateway, serve, run,
                     run.viewer, cli, app, web (the web app's server side) (278 files, one class each)
  agent\             Python 3.11, package sandbox_agent (agent loop, LLM clients, gateway client,
                     driver, panel worker) and pytest suites
  frontend\          viewer.html, live.html (copies of C:\Sandbox\frontend, unchanged; copied into the jar)
  frontend\app\     the web app: index.html, app.css, ES modules (pages\), test\ (node --test)
  shared\            scenarios\ and configs\ (copies of C:\Sandbox, unchanged)
  scripts\golden\    make_golden.ps1 and helpers (C++ goldens under build\golden\), secret scan, packer
  scripts\screenshots\ capture.mjs (the README screenshots, headless Chrome, Node built-ins only)
  testdata\golden\   cpp-golden.zip (the committed C++ goldens CI uses)
  .github\workflows\ ci.yml
  logs\  results\  build\   generated, gitignored
```

## Status and commands

- Phase 0 approved (23 Dec 2026). Phase 1 approved (23 Dec 2026): `docs/parity/phase-1-report.md`.
  Phase 2 approved (23 Dec 2026): `docs/parity/phase-2-report.md`. Phase 3 approved (23 Dec
  2026): `docs/parity/phase-3-report.md`. Phase 4 approved (23 Dec 2026):
  `docs/parity/phase-4-report.md`. Phase 5 approved (24 Dec 2026): `docs/parity/phase-5-report.md`.
  Phase 6 (live validation, final docs, tag `v1.0`) done 24 Dec 2026: `docs/parity/phase-6-report.md`.
- Web app (`docs/frontend-design.md`; steps 1–4 done 24 Dec 2026): `sandbox serve` (Java,
  127.0.0.1) serves it at `/` (`#/results`, `#/runs`, `#/live`, `#/compare`); the old panel stays at
  `/live.html` and both old pages are unchanged (a test pins their bytes). Live and replay runs are
  queued in Java and carried out by `python -m sandbox_agent worker` in the owner's own terminal,
  so the API key never reaches Java or the page; before a live run the worker waits until Groq's
  request count covers the run's worst case (Cancel on the page). JS tests: `cd frontend/app &&
  node --test "test/*.test.mjs"`. Screenshots: `sandbox serve --no-live --log-dir
  backend/build/screenshot-logs`, then `node scripts/screenshots/capture.mjs` (writes
  `docs/images/`; check them for paths and secrets before committing).
- Experiment CLI: `cd backend && gradlew installDist`, then `backend/build/install/sandbox-backend/bin/sandbox`
  (`run --strategy scripted|replay`, `list-scenarios`, `report`, `demo`, `viewer`, `serve`; run from the project folder).
  Replay and demo start the Python agent with no API-key variable in its environment; live runs
  stay in the Python agent, started by the owner. Phase 5 goldens:
  `scripts/golden/make_golden.ps1 -Parts reports,viewer` (via `-Command`; the frozen 10 Dec release CLI,
  `C:\Sandbox\runs\frozen-2026-12-24`, MANIFEST SHA-256 `8ec91139…`, run in place).
- Python agent: `agent/README.md` (`agent/.venv`, httpx + pytest only; `python -m pytest` in
  `agent/` needs `gradlew installDist` first).
- Tool Gateway: `cd backend && gradlew run --args="--port 8090"` (127.0.0.1 only; token in
  `logs/.gateway-token`, passed to the agent as `SANDBOX_GATEWAY_TOKEN`; never printed).
- Remote (owner decision, 23 Dec 2026): `origin` = `https://github.com/alpha730/Sandbox.git`.
  Layout there (owner decision, 23 Dec 2026, replacing the earlier two-branch layout): **`main` =
  this port** (the default branch; local `main` tracks `origin/main`; push with
  `git push origin main:main`), and **the C++ reference implementation is the tag `cpp-final`**
  (https://github.com/alpha730/Sandbox/tree/cpp-final; never move or delete it). Never force-push.
  `C:\Sandbox` stays the local C++ copy (read only) that the golden references are made from.
  CI (`.github/workflows/ci.yml`) runs on pushes and pull requests to `main`. CI results are read
  with `gh run list --branch main` / `gh run view` (the owner logs gh in), never with stored git
  credentials.
- Build and test (JDK 21): `cd backend && gradlew build`.
- C++ golden references (Windows, frozen C++ binaries, scripted/replay only):
  `powershell -File scripts\golden\make_golden.ps1` writes `build\golden\` (gitignored). After
  a secret scan (`scripts\golden\scan_secrets.ps1 build\golden`), `python -I
  scripts/golden/pack_golden.py build/golden testdata/golden/cpp-golden.zip` packs it into the
  committed zip (owner decision, 23 Dec 2026). The parity tests use `build\golden\` when present,
  otherwise the zip (unpacked into `backend\build\golden-zip\`), so CI runs them too.
- Logs are compared with `LogDiff` (identical except the design §6.4 masked fields).

## Coding conventions

- High cohesion, low coupling, **one class per file**, tests with every class: this is graded as
  an OOP project. Keep the C++ design patterns (Strategy, Decorator, Chain of Responsibility,
  Observer, Factory, State, Template Method, Builder) and keep the pattern table in the design
  doc true.
- Java: package root `io.github.alpha730.sandbox` with the C++ module names as sub-packages
  (`…sandbox.core`, `…sandbox.tools`, …). Classes `PascalCase`, methods and fields `camelCase`; immutable value
  types as records where possible; no raw `null` returns where an `Optional` fits; checked input
  errors name the file and field (`ScenarioError`, `ConfigError`).
- Python: one class per module, `snake_case` modules and functions, type hints everywhere,
  dataclasses for value types.
- Web app (`frontend/app`): plain HTML, CSS and ES modules, no framework and no build step. Every
  value from the server goes into the page as text (`dom.mjs`), never as markup; no inline script,
  style attribute, event handler or eval (the page's Content-Security-Policy is `script-src
  'self'`). Logic lives in pure modules (`*-model.mjs`, `format.mjs`, `steps.mjs`, `route.mjs`)
  with Node tests; only the pages and `diagram.mjs` touch the DOM. Rose only for attacker text and
  a met attack goal, mint only for a defense that held.
- Timing: `System.nanoTime()` in Java (as `steady_clock` in C++).
- JSON written to logs, requests and reports uses the canonical form described in the design
  (key-sorted, compact, nlohmann-compatible escaping and number format).
