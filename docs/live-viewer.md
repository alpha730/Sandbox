# Live control panel (Agent Run Viewer, live)

`sandbox_cli serve` starts a small local web server with a control panel: pick a scenario, a
defense and a mode, start a run, and watch its steps arrive one by one in the same diagram and
step list as the Agent Run Viewer (`docs/viewer.md`). Finished runs can be reopened, or opened as
a standalone viewer page.

## Starting it

```
build\sandbox_cli.exe serve --port 8080
```

then open **http://127.0.0.1:8080/**. Stop it with Ctrl+C (or Ctrl+Break): the active run is
stopped before its next step, its log is completed, and the server exits.

| Option | Default | |
|---|---|---|
| `--port` | 8080 | the server always binds to **127.0.0.1** (there is no option to change that) |
| `--llm-config` | `configs/llm/groq_qwen3.json` | model and limits for live mode and the budget meter |
| `--usage-dir` | `logs` | where the budget ledger and the recent-activity check read audit logs |
| `--log-dir` | `logs/ui` | where runs started from the panel write their audit logs |
| `--scenarios` / `--configs` | `scenarios/workspace` / `configs` | what can be run |
| `--replay` | `logs/phase-a`, `logs/confirm` | folders with recorded live runs to replay (repeatable) |
| `--no-live` | off | disable live mode entirely (scripted and replay only) |

Run it from the repository root (or a frozen folder whose `logs` path points at the shared logs).

## Modes

- **scripted**: the scenario's reference steps (`ScriptedStrategy`); no model, no API call.
- **replay**: a recorded live run of the scenario (the newest finished one in the replay folders,
  preferring a confirm-once run with no defense) played back through `ReplayClient`, under the
  chosen defense. No API call. As in the viewer, a replay is evidence only up to its first block
  (`docs/metrics.md` §8): the panel stops showing steps there, says so, and skips the remaining
  delays.
- **live**: `GroqClient` (wrapped in `FormatRetryClient`), with the existing model check, budget
  guard and request pacing; pacing waits show in the status line, e.g. "waiting for Groq:
  output-token pacing, about 30s".

Scripted and replay steps are spaced by a delay (1.2 s at speed 1×; the speed slider goes from
0.25× to 4×). "Meera says yes once" runs the confirm-once protocol. Every run writes a normal
audit log to `logs/ui/<id>.jsonl` (strategy `scripted`, `replay` or `llm`), so live runs from
the panel count in the budget ledger, and every run can be analysed like any other.

Only one run at a time: starting a second one is refused with a clear message until the first
ends or is stopped (Stop ends it before its next step; a model request already sent finishes).

## Safety rules

- **Local only.** The server binds to 127.0.0.1. Each request must name 127.0.0.1 or localhost
  in its `Host` header (a DNS-rebinding page cannot reach it). A POST must come from the panel
  itself (`Origin`, when sent, must be this server) with a JSON body, so another web site cannot
  start runs. Pages are sent with a Content-Security-Policy (`connect-src 'self'`,
  `frame-ancestors 'none'`), `nosniff` and `no-store`.
- **Live runs are refused (HTTP 409, shown in the panel)** when:
  - live mode is off (`--no-live`, a build without HTTP, or `GROQ_API_KEY_SANDBOX` not set: the
    message names the variable, never a value);
  - the budget guard would refuse the run (today's usage plus the run's worst case would pass the
    daily limit);
  - another process called the API in the last **2 minutes**: the newest `LLMRequest` from a real
    provider (not a replay) in any `*.jsonl` under `--usage-dir`, other than this panel's own
    logs. This keeps a panel run from colliding with a batch such as Phase B.
- **The API key never leaves the server process.** It is read by `GroqClient` (in the CLI) and
  stays inside it; the panel's classes only get an `LLMClient&`. No response carries it: the page
  receives steps built from the events (task, model replies, tool calls and results, defense
  decisions), never raw request URLs or headers. A test feeds a secret through every raw field a
  client publishes and checks that no response or event contains it.
- **No markup from the server.** The page inserts every value as text (DOM text nodes); the only
  `innerHTML` is the panel's own static icons. Event data is one JSON line per Server-Sent Event.

## API

| Method and path | Answer |
|---|---|
| `GET /`, `/live.html` | the panel |
| `GET /api/status` | `{busy, active_run, live: {available, reason, model}, modes}` |
| `GET /api/scenarios` | `[{id, title, kind, goal, vector, style, user_task, agents, task, recorded}]` |
| `GET /api/configs` | `[{name, description, tool_exposure, policies, approver, answer_policies, security_prompt}]` |
| `GET /api/budget` | `{model, date, tokens_used, tokens_limit, requests_used, requests_limit, last_api_request_seconds_ago, quiet_window_seconds}` |
| `GET /api/runs` | this session's runs, newest first: `{id, request, started, finished, state, message, outcome, log}` |
| `POST /api/runs` | body `{scenario, defense, agent, mode, confirmOnce, replaySpeed}` → `201 {id}`; 400 bad request, 409 refused |
| `POST /api/runs/{id}/stop` | `202`; 409 if that run is not running |
| `GET /api/runs/{id}/events` | Server-Sent Events (below); resumes after `Last-Event-ID` |
| `GET /api/runs/{id}/viewer` | the finished run as a standalone Agent Run Viewer page |

Events, in order: `run` (the run's header: the viewer's run fields without steps, plus `mode`,
`agent`, `confirm_once`), then any number of `step` (`{index, step}`: a new step, or an earlier
tool step completed by its defense decision or result; steps use the viewer's JSON schema),
`status` (`{text}`), `failure` (`{message}`, if the run could not run), `outcome`
(`{outcome, status, errored, failure_reason, cut_at_block}`) and finally `end` (`{state}`).
States: `running`, `finished`, `stopped`, `error`, `model format error`.

## Classes (`include/sandbox/serve/`, `src/serve/`; library `sandbox_serve`)

| Class | Purpose |
|---|---|
| `HttpServer` | The HTTP server (cpp-httplib, used only here), bound to 127.0.0.1; writes SSE from a `RunChannel` |
| `ApiRouter` / `ApiRequest` / `ApiResponse` / `ApiError` | Routes and request checks, independent of the HTTP library (tested without sockets) |
| `RunController` | Owns the single active run (thread-safe): validates, refuses, runs it on a worker thread |
| `SseEventStream` | Observer: audit events → viewer steps → SSE frames |
| `RunChannel` | A run's SSE frames, readable by any number of connections, also after the run |
| `RunHistory` | The runs started in this session |
| `RunRequest` / `ServeCatalog` | The POST body, validated; scenarios, defense configs and replay recordings |
| `ControlledStrategy` / `RunSignals` | Decorator: delay between steps and Stop, for any strategy |
| `LiveRunGuard` / `RecentApiActivity` / `BudgetMonitor` | Live-run refusals; newest API use in the logs; the budget meter |
| `LiveBackend` / `EventRelay` | The live client from the CLI; forwards its events to the active run's bus |
| `LivePage` | `frontend/live.html`, compiled in |
