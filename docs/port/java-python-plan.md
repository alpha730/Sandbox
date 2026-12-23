# Port plan: C++ sandbox → Java backend + Python agent

Owner: Aarav Kulshrestha · Written 23 Dec 2026 · Status: approved plan, phase 0 not started

The C++ project in `C:\Sandbox` is finished, tested and has all experiment results. This plan
rebuilds it as two parts — a **Java backend** that owns the data, tools, defenses and logs, and a
**Python agent** that only talks to the model — **without** losing the existing results.

## 1. Goals

1. Same experiment, new architecture: Java backend + Python agent, same behaviour as C++.
2. Keep every existing result valid: same scenario, config and audit-log formats, so old logs,
   reports, the Agent Run Viewer and the live control panel keep working.
3. Security by design: the agent never touches tools or data. Every tool call goes through the
   Java **Tool Gateway**, which runs the defense chain first.
4. Swappable agents: any agent (the plain Python agent, later a LangGraph agent such as the old
   "tester agent") can be tested against the same attacks and defenses.

## 2. Non-goals

- No new experiments, scenarios or defenses during the port.
- No re-run of the full experiment (see §8).
- `C:\Sandbox` is never modified. It stays the reference implementation and the source of results.

## 3. Architecture

```
          Python (agent)                             Java (backend)
┌──────────────────────────────┐         ┌─────────────────────────────────────────┐
│ Agent loop (plain, optional   │  HTTP   │ Run API: start run, scenarios, configs   │
│ LangGraph later)              │◀───────▶│ Tool Gateway → Defense chain → Tools     │
│ • builds the request          │  JSON   │ Sandbox state (inbox, calendar, drive)   │
│ • calls Groq (Qwen)           │         │ Success checks · Audit log (JSONL)       │
│ • proposes tool calls         │         │ Metrics · Reports · Viewer · Live panel  │
└──────────────────────────────┘         └─────────────────────────────────────────┘
```

| Java backend | Python agent |
|---|---|
| Loads scenarios and configs, builds the fake office | Holds the conversation |
| Places the injection | Calls Groq (temperature 0, max_tokens 800) |
| **Tool Gateway: runs every call through the defense chain** | Proposes tool calls to the gateway |
| Executes tools on fake data; returns results with trust labels | Sends the final answer |
| Runs success checks, writes audit logs | Handles 429/format retries, pacing |
| Budget guard, metrics, CSV/HTML reports, viewer, live panel | Reads the API key from `GROQ_API_KEY_SANDBOX` |

The API key exists **only** in the Python process. Java never sees it.

## 4. One run, step by step

1. Java: `POST /runs` → builds the sandbox, returns `run_id`, system prompt, task, tool schemas.
2. Python asks Groq; the model proposes `share_file(...)`.
3. Python: `POST /runs/{id}/tools` with the call.
4. Java runs the defense chain → allow (executes, returns output + trust label) or block
   (returns `blocked` + reason). Everything is logged.
5. Repeat until the model answers; Python: `POST /runs/{id}/answer`.
6. Confirm-once: Java returns the fixed "Yes, please go ahead with what you suggested." message;
   Python continues with the same step limit.
7. Java runs answer policies (output filter), success checks, writes `RunFinished`.

## 5. Parity rules (what keeps the old results valid)

- **Byte-identical model requests.** Python must send Groq the same request structure as the C++
  `LLMStrategy`: same system prompt, tool schemas and descriptions, message order, temperature 0,
  max_tokens 800. A test compares a Python-built request with a logged C++ request and fails on
  any difference. If LangGraph cannot guarantee this, use a plain loop.
- **Same file formats.** Scenario JSON, defense configs, LLM configs and audit-log JSONL are read
  and written exactly as in C++. Old logs must load in the Java reports and viewer.
- **Same defense logic.** Policies, address rules, look-alike detection, approval rules and the
  output filter produce the same decisions as C++.
- **Same checks and metrics.** Success checks and every metric in `docs/metrics.md`, including the
  deduplicated ASR and fpr_task, give the same numbers from the same logs.

## 6. Tech choices

| Need | Java | Python |
|---|---|---|
| Build | Gradle, Java 21 | Python 3.11, `pyproject.toml` |
| JSON | Jackson | standard `json` |
| Tests | JUnit 5 | pytest |
| HTTP server | `com.sun.net.httpserver` or Javalin (ask first) | — |
| HTTP client | — | `httpx` or `requests` (ask first) |
| Timing | `System.nanoTime()` | — |

Any other dependency needs the owner's approval first.

## 7. Phases

Each phase stops for review; the next starts only when the current one is green. Commit and
push after each phase. No live API calls before phase 4.

| Phase | Build | Done when |
|---|---|---|
| **0. Design** | `docs/java-python-design.md`: component diagram, C++→Java/Python class map, exact HTTP API contract (start run, get tools, execute tool, blocked/error responses, submit answer, confirm-once, run status), key handling, log compatibility, test plan, folder layout | Owner approves the design |
| **1. Java core** | Core types, sandbox/workspace state, all 18 tools, ToolRegistry, scenario loading, success checks, audit logging; JUnit tests ported from C++ | Loads/rejects exactly the same scenario files as C++; scripted runs produce the same logs and outcomes |
| **2. Java defenses** | SecurityPolicy, DefenseChain, GuardedTool, ApprovalGate, all policies, answer filter, all configs | Scripted grid (every scenario × every config) matches C++ decisions and outcomes |
| **3. Tool Gateway** | Java HTTP API, run controller, one run at a time, localhost only | A test client completes full scripted runs over HTTP, logs identical to C++ |
| **4. Python agent** | Agent loop, Groq client, retries, pacing, budget check, gateway client; pytest with a fake LLM | Request-parity test passes; fake-LLM runs match C++; then ONE live smoke test of the positive control |
| **5. Reports and UI** | Metrics, CSV/HTML reports, viewer exporter, live control panel on the new backend | Same tables and viewer pages from the existing C++ logs |
| **6. Validation** | Small live check | See §8 |

## 8. Validation instead of a full re-run

| Check | Cost | Proves |
|---|---|---|
| Scripted grid, every scenario × every defense | Free | Tools, defenses, checks match C++ |
| Replay of saved C++ live runs through the Java defenses | Free | Same real replies get the same decisions |
| Live sample: positive control + 2–3 Phase B attacks under none and full, confirm-once | ~1 day of budget | The whole Python → Groq → Java path works |

If all three match, the existing C++ results are reported as reproduced by the new version.
A full re-run is needed only if the prompts, tool descriptions, message format, model, settings
or defense logic change.

## 9. Folder layout (new project)

```
C:\SandboxJP\
  CLAUDE.md                 rules for Claude Code in this project
  docs\                     design, API contract, parity report
  backend\                  Java (Gradle): core, workspace, tools, security, gateway, run, reports
  agent\                    Python: agent loop, Groq client, gateway client, tests
  frontend\                 viewer.html, live.html (copied from C:\Sandbox, unchanged)
  shared\                   copies of scenarios\ and configs\ from C:\Sandbox
  logs\  results\           gitignored
```

## 10. Rules for every session

- Never modify `C:\Sandbox`. Read it as the reference.
- No live API calls before phase 4; never two live processes at once (shared budget).
- The API key comes from `GROQ_API_KEY_SANDBOX`; never log, print or commit it.
- Keep high cohesion, low coupling, one class per file, tests with every class (OOP project).
- Stop at the end of each phase and summarise.

## 11. Risks

| Risk | Mitigation |
|---|---|
| Model requests differ from C++ and results shift | Request-parity test (§5) |
| Two languages, more to break | Strict API contract, phase gates, parity tests |
| Budget clash with other live runs | No live calls before phase 4; one live process at a time |
| Course may require a single language | Check with the course coordinator before phase 1 |
