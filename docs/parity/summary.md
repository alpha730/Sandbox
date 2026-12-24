# Parity summary: Java + Python port vs the C++ reference

The port was accepted phase by phase only when its outputs matched the C++ project's. Logs are
compared after masking only the time fields of design §6.4 (times, latencies, nanosecond
timings). The reports linked below hold the details.

## The C++ reference

| | |
|---|---|
| Source | tag [`cpp-final`](https://github.com/alpha730/Sandbox/tree/cpp-final) (commit `cceb11d`), the finished C++ project; local copy `C:\Sandbox`, read only |
| Phases 1–4 goldens | frozen CLI `C:\Sandbox\runs\frozen-2026-12-06` (`sandbox_cli.exe` SHA-256 `24572505…`), scripted and replay modes only |
| Phase 5 goldens | frozen CLI `C:\Sandbox\runs\frozen-2026-12-24`: the 10 Dec release that wrote `C:\Sandbox\results`. `sandbox_cli.exe` SHA-256 `fa96106678b633050f95356f12438f1931537376d9567006c8aeb6e73fa643fc`. `MANIFEST.json` SHA-256 `8ec9113934272ec26ad7f509f5632cb44bb9e02e1eff9753973eb85987da6469` on disk (CRLF), `adba4cad135243928eb41eccc827b6fac0e89a87007e2482bd39ea0dc10a142e` as committed (LF, branch `cpp-refernce`, commit `507ae60`) |
| How goldens are made | `scripts/golden/make_golden.ps1` (one command, output under `build/golden/`, never edited by hand); committed for CI as `testdata/golden/cpp-golden.zip` after a secret scan |
| C++ live logs | read in place from `C:\Sandbox\logs` (Phase A, confirm-once, Phase B); 8 of them, plus the 11 Phase B recordings, are committed as fixtures after a secret scan |

## Results by phase

| Phase | What must match | Result | Report |
|---|---|---|---|
| 1 Java core | Loader verdicts on a 109-case corpus | 109/109 same verdict (107 the same message, 2 the same file/field) | [phase-1](phase-1-report.md) |
| | `list-scenarios` over the 65 scenarios | identical | |
| | Scripted logs, config `none`, every scenario × agent type, plain + confirm-once | 274/274 identical | |
| | Canonical JSON (nlohmann `dump()`) over every golden log line | byte-identical (27,930 lines) | |
| | Tool schemas offered to the model | 18/18 identical | |
| 2 Defenses | Scripted grid: 10 configs × 137 runs × plain/confirm-once | 2,740/2,740 logs identical | [phase-2](phase-2-report.md) |
| | Phase B replay matrix (11 recordings × 7 defenses) | 77/77 same verdict and detail; replay logs identical | |
| | `defense-config.md` scripted table | reproduced exactly | |
| 3 Tool Gateway | The scripted grid over a real 127.0.0.1 socket | 2,740/2,740 logs identical | [phase-3](phase-3-report.md) |
| | Phase B replay over HTTP | 77/77 logs identical, request bodies included | |
| | Every error code of the API contract, concurrency, key/token hygiene | all covered by tests | |
| 4 Python agent | The scripted grid through the Python agent | 2,740/2,740 logs identical | [phase-4](phase-4-report.md) |
| | The 77 Phase B replays through the Python agent | 77/77 logs and verdicts identical | |
| | Request parity: every logged C++ request rebuilt (P1), next message (P2), replay (P3) | byte-identical; 72/72; 77/77 | |
| | One live smoke run | strict parity accepted every request; request 1 byte-identical to the C++ build's | |
| 5 Reports and UI | `report` over the C++ live logs (Phase A + confirm, Phase B, Phase B replay) | 11/11 files byte-identical to `C:\Sandbox\results` | [phase-5](phase-5-report.md) |
| | Scripted run of the full grid → metrics.csv | identical except the two defense-time columns | |
| | HTML run / compare / results pages | 226 cases byte-identical | |
| | Demos (replay through the Python agent) | identical after masking times | |
| | Viewer pages (15 over golden logs; showcase; a 70-run Phase B page) | byte-identical | |
| | Live panel end to end (fake model), refusals included | 8 + 4 tests pass | |
| 6 Validation | Live batch through Java + Python vs C++ Phase B: 10 attack cases × `none`/`full` + 8 benign under `full`, confirm-once | same conclusions: `none` 2/10 → 8/10 after yes (C++ 3/10 → 9/10); `full` 0/10 → 0/10 (C++ the same); `fpr_task` 0/8 (C++ 0/8); 22/28 rows and 124/132 values agree; every rate inside the other's Wilson interval | [phase-6](phase-6-report.md) |

## Accepted differences

| What | Why |
|---|---|
| 2 loader messages word a JSON syntax error differently | the same file, field and `invalid JSON:` prefix; the parser's own wording differs (phase 1) |
| Defense-time columns and run times | timings of a different machine and run; masked everywhere |
| `/api/status` has an extra field `worker` | the panel runs live and replay through the Python worker (owner decision 6); the page ignores the field |
| Live runs are not repeatable bit for bit | temperature 0 is not fully deterministic at the provider; phase 6 compares conclusions, not rows |
| The Python client follows Groq's request count (`x-ratelimit-*-requests`) and waits before a run or request it cannot cover; `requestsPerDay` 100 | Groq lowered the limit from 1000 to 100 during phase 6; the C++ version never met it (design doc §13). Live logs gain `RateLimitWait` events only; scripted and replay logs are unchanged |

## Tests

At v1.0: Java (JUnit 5) and Python (pytest) suites run on Windows and Ubuntu in CI
(`.github/workflows/ci.yml`), with no network and no API key. The counts are in the phase 6 report.
