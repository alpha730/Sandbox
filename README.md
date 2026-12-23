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
- Phase 5, runner, metrics and reports: the `sandbox` CLI (`run`, `list-scenarios`, `report`,
  `demo`) gives the same runs.csv, metrics.csv and HTML reports as the C++ CLI
  (`docs/parity/phase-5-report.md`). The viewer and the live panel come next.

Design and API contract: `docs/java-python-design.md`. Build and test: `cd backend && gradlew build`
(JDK 21).
