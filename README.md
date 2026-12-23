# Agent Security Sandbox: Java + Python port

A port of the Agent Security Sandbox (indirect prompt-injection attacks on LLM agents, measured
against a set of defenses) from C++ to a Java backend and a Python agent.

## Branches of this repository

| Ref | Contents |
|---|---|
| `main` (default branch) | **This port**: Java backend (`backend/`), Python agent (`agent/`), the scenario and defense files copied unchanged (`shared/`), the viewer pages (`frontend/`). |
| tag [`cpp-final`](https://github.com/alpha730/Sandbox/tree/cpp-final) | The finished **C++ reference implementation** (results, frozen binaries, reports), preserved unchanged. |

The two have separate histories. CI (`.github/workflows/ci.yml`) runs on `main`. The golden
references the parity tests compare with are made from a local copy of the C++ project
(`C:\Sandbox`, read only) by `scripts/golden/make_golden.ps1`.

## Status

Built in phases, each checked against the C++ version (`docs/parity/`): logs from the Java engine
must be identical to the C++ logs except for timings.

- Phase 1, Java core: done (`docs/parity/phase-1-report.md`).
- Phase 2, defenses: done (`docs/parity/phase-2-report.md`).
- Phase 3, Tool Gateway (the HTTP interface the Python agent uses): done
  (`docs/parity/phase-3-report.md`). Start it with `cd backend && gradlew run --args="--port 8090"`.
- Phase 4, Python agent (`agent/`): done (`docs/parity/phase-4-report.md`).
- Phase 5, runner, metrics, reports, viewer and live panel: the `sandbox` CLI (`run`,
  `list-scenarios`, `report`, `demo`, `viewer`, `serve`) gives the same runs.csv, metrics.csv, HTML
  reports and viewer pages as the C++ CLI (`docs/parity/phase-5-report.md`).

Design and API contract: `docs/java-python-design.md`. Build and test: `cd backend && gradlew build`
(JDK 21).

## Live control panel

The panel is the C++ project's page (`frontend/live.html`, unchanged), served by Java on
127.0.0.1 only. Scripted runs run in Java. Live and replay runs are queued by Java and carried out
by a Python **worker that you start in your own terminal**: the API key lives only in that
process, never in Java or the page. One run at a time; live runs are refused by the daily budget
guard and while another process used the API in the last 2 minutes.

1. Build once: `cd backend && gradlew installDist` and set up `agent/.venv` (`agent/README.md`).
2. Terminal 1, from the project folder, start the panel:

   ```
   backend\build\install\sandbox-backend\bin\sandbox serve --port 8080
   ```

   It prints the URL and where it wrote the session token (`logs/.gateway-token`; the token is
   never printed). Options: `--no-live`, `--replay <log folder>` (recordings to replay; default
   `logs/phase-a` and `logs/confirm` here or in `C:\Sandbox`), `--log-dir logs/ui`,
   `--no-extra-usage-dir` (do not count `C:\Sandbox\logs` in the budget).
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
4. Open http://127.0.0.1:8080/ and press **Run**. The timeline fills in as the run goes; each
   finished run opens in the Agent Run Viewer from the history list.

Stop the worker and the panel with Ctrl+C. Without a worker the panel still runs scripted runs,
and says why live and replay runs are off.
