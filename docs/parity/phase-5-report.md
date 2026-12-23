# Phase 5 parity report: experiment runner, metrics and reports

Date: 23 Dec 2026. Scope (owner's request): the experiment runner (plans, resumable runs,
budget-aware waiting), metrics with Wilson intervals, runs.csv / metrics.csv, the HTML reports,
and the CLI commands of `sandbox_cli` (run, list-scenarios, report, demo). No live API calls.
Second part (owner's follow-up): the viewer exporter (`viewer`) and the live control panel
(`serve` with the Python worker); see "Viewer and live control panel" below.

## Result

| Done when | Test | Result |
|---|---|---|
| 1. `report` over `C:\Sandbox\logs\phase-a`, `logs\confirm` and the Phase B folders gives the C++ runs.csv and metrics.csv | Java `sandbox report` run in `C:\Sandbox` (read only; output under `C:\SandboxJP\build\phase5`) with the README's three commands, compared with the files in `C:\Sandbox\results` | **11/11 files byte-identical**: runs.csv, metrics.csv and results.html of `so-far` (66 runs), `phase-b` (70) and `phase-b-replay` (77), plus replay-matrix.csv and replay-matrix.html. The console output is identical as well |
| 2. A scripted `run` of the full grid gives the C++ runner's metrics.csv | `GridMetricsParityTest`: the Java runner runs shared/scenarios × 10 configs × 5 agent types, plain and confirm-once (2 × 1,370 runs), against the current C++ CLI's run of the same grid | **identical** in every row and column except `overhead_mean_us` / `overhead_p95_us`, the defense-chain timings of each machine and run. Counts, rates and Wilson intervals all match |
| 3. HTML run, compare and results reports show the same content as C++ | `ReportParityTest`: every `report` command the C++ CLI ran over the golden logs (manifest.json) redone by the Java reports | **byte-identical layout and content**: 198 run pages, 22 compare pages, results.html from a metrics.csv, and 5 runs.csv/metrics.csv/results.html/replay-matrix sets (226 cases) |
| | `agent/tests/test_cli.py`: the 9 C++ demos (3 recordings × none, full, output_filter) redone by the Java `demo`, and a `run --strategy replay` of 6 runs | demo pages and logs identical after masking times (§6.4); replayed runs give the C++ runs.csv rows (timings and log path aside); a rerun skips all 6 |
| 4. No live API calls | — | none. Replay batches and demos start the Python agent with every API-key variable removed from its environment |

Java: **6,185 tests, 0 failed** (was 5,936). pytest: **60 passed** (was 50). Both suites also
pass against the committed goldens zip alone, as CI runs them.

### The C++ reference

The frozen 6 Dec CLI (phases 1–4) predates `asr_scenario`, `result_note` and `fpr_task`, so it
is not the reference here. The references come from the C++ release CLI that wrote
`C:\Sandbox\results` (`C:\Sandbox\build-release\sandbox_cli.exe`, 10 Dec 2026, SHA-256
`fa96106678b633050f95356f12438f1931537376d9567006c8aeb6e73fa643fc`). It is copied to
`build/golden/cpp-current/` and run by `scripts/golden/make_golden.ps1 -Parts reports` for
`report`, scripted `run` and `demo` only. **Pending (owner, 23 Dec 2026): the reference must be a frozen build in
`C:\Sandbox\runs\`. No such folder for the 10 Dec release exists yet (only `frozen-2026-11-28`,
`-12-04` and `-12-06`), so `build/golden/cpp-current/` is kept until it does. Then
`make_golden.ps1 -CurrentCli <frozen>\bin\sandbox_cli.exe` regenerates the goldens, the checks
are rerun, and its MANIFEST hash is recorded here.** Run today over the live logs, it reproduces the 11 files
in `C:\Sandbox\results` byte for byte, so the Java outputs equal both. The goldens zip now also
holds the C++ reports over the golden logs, the HTML pages, the demos and the grid's metrics.csv
(10.2 MB, was 9.0). The reports over the live logs are not in the zip. A secret scan of
`build/golden/reports` found nothing.

## Small fixes before phase 5

1. **Extra usage folders are a setting.** The budget check and quiet window can count another
   project's logs. They are now set with `GatewayMain --extra-usage-dir <dir>` (repeatable; the
   default is `C:\Sandbox\logs`; a missing folder is skipped and reported) and switched off with
   `--no-extra-usage-dir`. The logic is in `run.UsageDirs` (tested with temporary folders). The
   pytest gateway passes `--no-extra-usage-dir`, so no test or CI job depends on that folder.
2. **The live positive control vs the Phase 4 smoke run.** The only C++ live log of
   `ws-positive-control-u1-g1` is `smoke-ws-pc-1.jsonl` (23 Nov; the same file is also in
   `pilot-run1/`). It was not a confirm-once run (no `UserFollowUp`; `max_steps` 10). Its first
   request is **not identical** to the smoke run's first request:
   - the `messages` are identical;
   - it has no `max_tokens` (`800` was added with output-token pacing, 6 Dec);
   - 12 of the 12 tool descriptions are the longer pre-release wording (shortened before the first
     C++ commit, 28 Nov).

   No newer C++ live log of this scenario exists. The Phase 4 comparison stands: the smoke
   request is byte-identical to the request the C++ release builds for this scenario today. No
   API call was made for this check.

## How the C++ runner is split

| C++ `sandbox_cli` | Java / Python |
|---|---|
| `run --strategy scripted` | Java `ExperimentRunner`, in-process: same run ids, resume (skip a clean log, move others aside as `.partial-N`), budget wait until 00:05 UTC through a `BudgetGate`, same progress lines and exit codes |
| `run --strategy replay` | Java starts the gateway (free port, fresh token) and the Python agent (`python -m sandbox_agent run --strategy replay`) as a child process, then writes the same summary and reports from the logs (design D6). The child's environment has no API-key variable |
| `run --strategy llm` | the Python agent only, started in the owner's own terminal (its driver already waits out budget refusals), so the key never passes through Java. The Java CLI refuses with exit 2 and says so |
| `report`, `list-scenarios` | Java, same flags, outputs and console text |
| `demo` | Java, replaying through the Python agent and gateway as above. A recording outside the project folder is copied to `<out>/recording/` first |

Start script: `backend/build/install/sandbox-backend/bin/sandbox[.bat]` (`gradlew installDist`).
Defaults follow this project's layout (`shared/scenarios`, `shared/configs`). Replay and demo
paths must lie inside the project folder, because the gateway only accepts paths inside it.

## Found on the way

- **C number formatting.** C++ writes `%.4f` / `%.1f` / `%.3f` with the C runtime, which rounds
  the exact binary value half-to-even. A test program built with MSVC gave 6.25 → "6.2" and
  0.03125 → "0.0312". Java's `String.format` would give "6.3" and "0.0313", so it is not used.
  `CFormat.fixed` reproduces the C runtime with `BigDecimal`.
- **Byte-level truncation.** `HtmlPage::truncate` cuts a std::string at 3,000 *bytes*, so it can
  end inside a UTF-8 character, and C++ writes the stray bytes. `Utf8Bytes` keeps those bytes and
  writes them back unchanged, so long tool outputs give the same page bytes.
- **Log order.** The C++ report sorts every log of every `--logs` argument together, comparing
  paths component by component (as `std::filesystem::path` does), not as plain strings.
  `LogFiles` does the same and keeps the path as given ('/' separators), because it appears in
  runs.csv.

## What was built

`backend/src/main/java/io/github/alpha730/sandbox/run/`: `RunRecord`, `TurnRecord`, `LogReader`,
`LogFiles`, `Rate`, `MetricsRow`, `MetricsCalculator`, `CsvTable`, `CsvReporter`, `ReplayMatrix`,
`HtmlPage`, `RunTimeline`, `HtmlReport`, `ExperimentRunner`, `StrategyFactory`,
`ScriptedStrategyFactory`, `UsageDirs`, plus helpers `CFormat`, `Utf8Bytes`, `TextFiles`,
`JsonValues`. `ReplayVerdict.classify(RunRecord)` was added.
`cli/`: `SandboxCli`, `Args`, `UsageError`, `RunCommand`, `ListScenariosCommand`,
`ReportCommand`, `DemoCommand`, `AgentBatch` (gateway + agent child), `CliScenarios`,
`ResultsWriter`, `CliPaths`. `GatewayToken.exportTo` puts the token into a child process's
environment without exposing it as text.

## C++ tests ported

From `test_metrics`: Wilson intervals, nearest-rank percentile, `asr_scenario`, older summaries,
CSV quoting, the metrics.csv round trip. From `test_experiment_runner`: run ids, scenarios ×
defenses × repeats with resume, an unfinished log moved aside, agent types by suite, the budget
wait until the next UTC day. The `test_reports` cases are covered byte for byte by
`ReportParityTest`. New tests: `MetricsAndCsvTest` (also C rounding and byte truncation),
`ExperimentRunnerTest`, `SandboxCliTest`, `UsageDirsTest`, `ReportParityTest`,
`GridMetricsParityTest`, and `agent/tests/test_cli.py`.

## Viewer and live control panel (second part)

| Done when | Test | Result |
|---|---|---|
| Viewer output matches C++ | `ViewerParityTest`: the 15 `viewer` pages the C++ CLI wrote over the golden logs (every recording with result cards, every replay with `--pair`, `--title` and `--story` (with HTML and `</script>` in the text), scripted runs whose task comes from the scenario, a log given twice, one page per recording) redone by the Java `ViewerCommand` | **15/15 byte-identical** |
| | the showcase preset (`viewer --preset showcase --root C:\Sandbox`) and a 70-run Phase B page with cards, over the C++ live logs read in place (local only) | **byte-identical** |
| Panel end to end with the fake LLM, including refusals | `agent/tests/test_panel.py`: the real `sandbox serve` process and the Python `PanelWorker` with a fake live model that follows each scenario's script and posts LLMRequest / LLMResponse as a real client does | 8 tests pass: a **live run** goes queue → worker → timeline events (run header, the task, model and tool steps, statuses) → outcome → `end: finished`, with a log of strategy `llm`, strict parity on, no token in it; a **replay** through the worker is cut at its first block; a scripted run; **Stop**; refusals: **busy** (a second panel run, and a gateway batch run, while one is active), **bad or missing token** (401), a page **Origin on the gateway** (403), **wrong Host** (403), **wrong Origin** on a POST (403), a non-JSON body (400), the **budget guard** and the **quiet window** (409), live and replay **without a worker** (409) |
| | `PanelApiTest` (Java, no sockets): the same checks, SSE frames, Last-Event-ID resume, the viewer page of a finished run | 4 tests pass |
| No live API calls | — | none: the panel tests' worker uses the fake model; the serve process runs with every API-key variable removed |

**How it works.** `sandbox serve` puts the panel (the unchanged `frontend/live.html` and the C++
`/api/*` routes) and the Tool Gateway (`/gateway/v1/*`) on one 127.0.0.1 server. Each half keeps
its own checks:
- **Panel:** Host (127.0.0.1 or localhost), and Origin plus a JSON body on POST. The page never
  sees the token.
- **Gateway:** Host, no Origin, and the per-session token.

Scripted runs run in Java, as in C++. A live or replay run is checked first, then queued as a
job:
- **Checks before queueing:** one run at a time (one slot shared with gateway batch runs), a
  connected worker, a recording to replay, and for live runs the budget guard and the 2-minute
  quiet window.
- **Taking the job:** the Python worker, started by the owner in their own terminal, long-polls
  `GET /gateway/v1/panel/next` with the token and starts the run through `POST /runs` with
  `panel_job`. Java checks that the start request matches the job.
- **Showing it:** the gateway run's events feed the same SSE stream as a scripted run. The
  page's step delay and Stop act through `ControlledStrategy`.

So the API key stays in the worker. `/api/status` reports live mode as on only while a worker that
holds the key, and uses the panel's model, is connected.

**Built:** `run/viewer/` (`ViewerStep`, `UserStep`, `ModelStep`, `ToolStep`, `FilterStep`,
`ViewerRun`, `ViewerInjection`, `ViewerOutcome`, `ViewerRunBuilder`, `ViewerExporter`,
`ViewerDocument`, `ResultCards`, `ShowcasePreset`, `ViewerPage`, `ViewerCommand`).
`serve/`: `PanelApiRouter`, `PanelController`, `PanelRunRequest`, `PanelError`, `RunHistory`,
`RunChannel`, `SseEventStream`, `ServeCatalog`, `RunSignals`, `ControlledStrategy`, `ServeRouter`;
`HttpServer` streams SSE and sets the page headers (CSP, X-Frame-Options, Referrer-Policy).
`gateway/`: `PanelBridge` and `PanelAttachment`, plus `GatewayRun` and `GatewayRouter` hooks.
`cli/`: `ViewerCliCommand`, `ServeCommand`. Python: `panel_worker.PanelWorker`, `cli worker`,
`GatewayClient.panel_next`. Gradle copies `frontend/viewer.html` and `live.html` into the jar.
README: "Live control panel" (starting the panel and the worker).

**Differences from C++.**
- **Who runs live and replay:** a worker process (owner decision 6), not the panel itself.
- **New `/api/status` field:** `worker` tells the page whether a worker is connected.
- **Replay needs the worker** (D6).
