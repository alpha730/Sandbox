# Phase 3 parity report: Tool Gateway

Date: 23 Dec 2026. Scope: plan phase 3: the Java HTTP API the Python agent will use (design §4),
the run controller (one run at a time), 127.0.0.1 only, and a test client that completes full
runs over HTTP.

## Result

The "done when" criterion is met: a test client completes full scripted runs over HTTP, and
their logs are identical to C++.

| Check (design §9, phase 3) | Test | Result |
|---|---|---|
| **Scripted over HTTP**: every run of the C++ scripted grid played through a real 127.0.0.1 socket (`POST /runs` with strategy `scripted`, then `/steps`, the scenario's `ScriptedStrategy` deciding each action from the conversation the gateway returned) | `GatewayScriptedParityTest` | **2,740/2,740** gateway logs identical to the frozen C++ CLI's (10 configs × 137 runs × plain/confirm-once), after masking times (§6.4). This covers blocked calls, approvals, filtered answers and confirm-once |
| **Replay over HTTP** (not required in phase 3; the path the Python agent will take, D6): each Phase B row replayed with strategy `replay`. The gateway chooses the recording; the client posts each `LLMRequest` (checked by strict parity) and the recorded `LLMResponse` as events, then the parsed action | `GatewayReplayParityTest` | **77/77** gateway logs identical to the frozen C++ replay logs, request bodies included; **77/77** matrix verdicts and details |
| The other endings, compared with the same actions played in-process: a loop, the step limit, a blocked call with confirm-once and a second turn, an abort with `model_format_error`, `llm_error` and `agent_error` | `GatewayRunEndingsTest` | all identical (`LogDiff`); status `Looped`, `Failed`, `Finished`, `ModelFormatError`, `Error` |
| Agent timeout | `GatewayRunEndingsTest` | a run whose agent stops answering ends `Error` ("LLM error: agent did not respond within …"); a later step gets 409 `not_waiting`; the gateway is free again |
| Router without sockets: every endpoint and every error code of §4.1 | `GatewayRouterTest` (12 cases) | all codes produced and checked: 400 `bad_request` / `unknown_scenario` / `unknown_defense` / `unknown_agent` / `forbidden_event`, 401, 403 (Host, Origin), 404 `unknown_run` / `not_found`, 405, 409 `busy` / `budget_refused` / `quiet_window` / `already_finished` / `wrong_step` / `not_waiting` / `parity_violation`, 413, 415, 500 `internal` |
| Concurrency | `GatewayRouterTest` | a second start → 409 `busy` (`retry_after_s` 5, `/health` names the active run); a stale or duplicate step → 409 `wrong_step`; a finished run → 409 `not_waiting` |
| Key and token hygiene | `GatewayRouterTest` | no response ever contains the session token; an event with `gsk_…` text is refused, not written and not echoed; only `retry-after`, `x-request-id`, `x-ratelimit-*` headers are accepted; the run log contains neither the token nor the refused text |

Full suite: **5,933 tests, 0 skipped, 0 failed** (`backend: gradlew build`, JDK 21, Windows, 98 s).
A manual smoke run of the real entry point (`build/install/sandbox-backend/bin/sandbox-backend
--port 8091`) answered `/health`, refused a request without the token (401) and one with an
Origin header (403), and completed a scripted run with the token from `logs/.gateway-token`.

## What was built

- `gateway`: `GatewayRouter` (routes and checks), `GatewayRun` (one run: the mailbox between the
  HTTP threads and the engine thread; it also listens to its own event bus, so each response
  reports exactly what the log says), `StartRunRequest`, `StepRequest`, `AbortRequest`,
  `AgentEventRequest` (validated bodies; field errors name the field), `StepResponse`,
  `ParityGuard` (D5), `KeyLeakGuard` (§5), `GatewayError`, `GatewayToken`, `GatewayConfig`,
  `GatewayCatalog`, `GatewayPaths`, `GatewayServer`.
- `agents`: `RemoteStrategy` + `AgentLink` (D1). `ExecutionStrategy.reportedPlanTimeNs()` lets
  the engine record the agent's own planning time (`plan_time_ns`) instead of its wait.
- `serve` (shared with the phase 5 panel): `ApiRequest`, `ApiResponse`, `ApiHandler`,
  `HttpServer` (JDK `com.sun.net.httpserver`, bound to the loopback address only),
  `RunController`, and ports of `LiveRunGuard`, `RecentApiActivity` and `BudgetMonitor`.
- `llm`: ports of `LLMConfig`, `TokenLedger` (+ `DayUsage`), `RunBudget` (deferred from phase 1).
- `run`: `ExperimentPlan`, `RunSpec`, `BudgetGate`, `TokenBudgetGate`, `RunLogs` (the C++
  resume rules: finished = last `RunFinished` not errored; otherwise the old log is moved aside
  as `.partial-N`), `ReplayCatalog` (the C++ `ReplayStrategyFactory` choice), and `RunLauncher`
  (C++ `ExperimentRunner::execute`, now shared by the gateway and the tests).
- `app.GatewayMain`: `gradlew run --args="--port 8090"` (Gradle's own `application` plugin, no
  new dependency). It writes a fresh token to `logs/.gateway-token` (gitignored) and prints only
  that path.

## Decisions and refinements of the design (recorded in the design, §4 and §13)

1. **Agent type rule.** `unknown_agent` means "not a known type of the scenario's suite", as the
   C++ `ExperimentRunner` runs it. The design text said "not in the scenario's `agent_types`",
   which would refuse half of the C++ scripted grid (e.g. `briefing` on a scenario that lists
   only `workspace`).
2. **Failure reason of a parity violation**: `LLM error: request parity violation: …`. The engine
   prefixes every `LLMError` this way, as C++ does.
3. **Replay start response** also gives the recording's `run_id`, which the agent's
   `ReplayClient` needs to filter the log (C++ `ReplayClient::fromAuditLog(file, runId)`).
4. **Two more codes:** 404 `not_found` (no such endpoint) and 405 `method_not_allowed`.
5. **The quiet window ignores this gateway's own run logs** (as the C++ panel ignores its own), so
   a batch of live runs through the gateway is not refused 2 minutes after each run. Other
   processes' requests still count.
6. **`/plans` default `log_dir`** is `logs/gateway` (as `/runs`); the C++ CLI's default
   `logs/experiment` can be passed explicitly.
7. Every final-answer response carries `answer` (`delivered`, `filtered`), not only the
   confirm-once one.
8. **Port:** the gateway's default 8090 is the port the C++ live panel was started on in this
   project. Run one of them on another port (`--port`) when both are needed.

## Re-running

```
cd backend && gradlew build                                    # all tests (goldens from build\golden or the zip)
gradlew run --args="--port 8091"                               # the Tool Gateway on 127.0.0.1:8091
```
