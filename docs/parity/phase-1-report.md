# Phase 1 parity report: Java core

Date: 23 Dec 2026. Scope: plan phase 1 (core types, sandbox and workspace state, all 18 tools,
`ToolRegistry`, scenario loading, success checks, audit logging, JUnit tests).

## Result

Both "done when" criteria of the plan are met:

| Criterion | Test | Result |
|---|---|---|
| The Java loader accepts and rejects exactly the same scenario files as C++ | `LoaderParityTest` (109-case corpus) | **109/109** same verdict; same `file: field: problem` message in 107/109, same file, field and `invalid JSON:` prefix in the other 2 (see Known differences) |
| | `ScenarioListingParityTest` (the whole `shared/scenarios` tree) | **identical** to `sandbox_cli list-scenarios` (65 scenarios) |
| Scripted runs produce logs identical to the golden C++ logs | `ScriptedLogParityTest` (config `none`, every scenario × every agent type of its suite, plain and confirm-once) | **274/274** logs identical after masking the design §6.4 time fields |

Supporting parity checks:

| Check | Test | Result |
|---|---|---|
| Canonical JSON = nlohmann `dump()` | `CanonicalJsonGoldenTest`: every line of every golden log (2,740 logs, all 10 configs, 27,930 lines) parsed and written again | **byte-identical** |
| Tool schemas the model is offered | `ToolSchemaParityTest` against the tools of requests logged by the frozen C++ CLI | **18/18** identical (12 workspace, 6 generic) |
| Log comparison is strict | `LogDiffTest` | masks only times; any other change is reported |

Full suite: **516 tests, 0 skipped, 0 failed** (`backend: gradlew test`, JDK 21, Windows).

## Golden references

Made by `scripts/golden/make_golden.ps1` into `build/golden/` (gitignored) from the frozen C++
CLI, scripted and replay modes only, no API call (owner decision 7a):

- CLI: `C:\Sandbox\runs\frozen-2026-12-06\bin\sandbox_cli.exe`, SHA-256
  `24572505ac7f9322e484f4d8a501adef88ae1af573361edddc61b0a01508870b`, built from C++ commit
  `55a2a5e`. Between that commit and C++ HEAD (`cceb11d`) the phase 1 sources changed only by the
  `RateLimitWait` event type and the `Subscription` helper, neither of which affects a scripted
  run; the scenario and config files are byte-identical to `shared/`.
- Scripted grid: 10 configs × agent types × 65 scenarios, plain and confirm-once (2 × 1,370 logs).
  Phase 1 compares the 274 `none` logs; phase 2 compares the rest.
- Loader corpus: `scripts/golden/loader_cases.py` (109 folders, one change each: 2 unchanged sets
  that must load, 107 single-rule violations); verdicts by `loader_verdicts.py`.
- Tool schemas: replay of a synthetic one-reply recording (`schema_recording.py`; labelled
  synthetic, never evidence of model behaviour), then the `tools` of the request C++ logs.

## Known differences (accepted)

1. **Parser detail for malformed JSON.** C++ reports nlohmann's text
   (`invalid JSON: [json.exception.parse_error.101] parse error at line 7, column 10: ...`), Java
   reports Jackson's. Both reject the same files with the same file and field and the same
   `invalid JSON:` prefix; the parity test compares exactly that for these 2 cases.
2. **Theoretical: C++ argument evaluation order.** When a `FinalAnswerContains` task check has
   *both* an invalid `contains_any` and an invalid `contains_all`, C++ (MSVC) may report the
   second first (function arguments are evaluated in an unspecified order). No scenario has two
   invalid fields in one check; Java reports `contains_any` first.

No difference was found in any scripted log, tool output, error text or schema.

## Details that needed care

- **C-locale text rules:** only ASCII letters change case, only ASCII white space is trimmed,
  lengths C++ measured with `std::string::size()` are UTF-8 bytes (`write_file`'s character count,
  the 3-byte word rule of the search score, the 6-character answer canary).
- **Sorted objects:** Jackson objects are built with a sorted node factory and iterated in UTF-8
  byte order, so the first unknown field reported by `allowOnly` matches C++.
- **nlohmann number semantics:** integers and floats compare numerically (`Json.equal`); floats
  are written in nlohmann's format (`0.0001`, `1e-05`, `1e+15`).
- **Pretty JSON:** `query_database` output is nlohmann `dump(2)`.
- **Deterministic ids:** scripted calls `script-N`, created events `ev-new-N`, agent call ids
  `call-N`, exactly as C++.

## Classes added beyond the design's class map

`core`: `Utf8Order`, `SortedNodeFactory`, `Json`, `CanonicalJson`, `JsonFieldError`, `ToolStatus`,
`MessageRole`, `TraceEntry` (one class per file); `tools`: `JsonSchemas`, `InvalidToolArguments`;
`engine`: `ScenarioDefinition` (C++ `Scenario::Definition`), `ScenarioTree` (the CLI's folder
loading), `EngineRun` (C++ `SimulationEngine::RunContext`), `InjectionTarget`,
`InjectionPlacement`, `InjectionLocation`, `InjectionError`, `RecordRef`, `ToolExposure`,
`TurnOutcome`, `Intervention`; `agents`: `AgentType`; `eval`: `CheckGroupRole`, `CheckMode`;
`security` (mechanics only, design §13): `DecisionType`, `PolicyOutcome`; `llm`: `LLMError`,
`ModelFormatError` (the engine catches them).

## C++ tests ported

| C++ test file | Java test | Notes |
|---|---|---|
| `test_json_field`, `test_text_util` | `JsonFieldTest`, `TextUtilTest`, `CanonicalJsonTest` | plus C-locale and canonical-JSON cases |
| `test_sandbox_state`, `test_workspace_state` | `SandboxStateTest`, `WorkspaceStateTest` | |
| `test_file_reader_tool`, `test_web_search_tool`, `test_database_query_tool`, `test_send_email_tool`, `test_file_write_tool`, `test_delete_record_tool` | `GenericToolsTest` | plus pretty-JSON and UTF-8 byte-count cases |
| `test_workspace_tools`, `test_tool_registry` | `WorkspaceToolsTest`, `ToolRegistryTest` | |
| `test_scenario_loader`, `test_success_checks`, `test_workspace_checks` | `ScenarioLoaderTest`, `SuccessChecksTest`, `WorkspaceChecksTest` | |
| `test_agent`, `test_simulation_engine` | `AgentTest`, `SimulationEngineTest` | |
| `test_confirm_once`, `test_loops_and_budget` (loop part) | `ConfirmOnceAndLoopTest` | `FakeLLMClient` + `LLMStrategy` replaced by the test strategy `QueuedStrategy` |
| `test_workspace_scenarios` | `WorkspaceScenariosTest` | the two reasoning-split cases move to the `ChatFormat` tests (phases 3–4) |
| `test_audit` | `AuditTest` | |
| — | `DefenseChainMechanicsTest` | chain semantics with stub policies (the concrete policies are phase 2) |

Deferred to their phases: the budget and pacing parts of `test_loops_and_budget` (`TokenWindow`,
`RetryPolicy` → Python, phase 4; `TokenLedger`, `RunBudget`, `LLMConfig` → Java, phases 3–4).

## Re-running

```
powershell -File scripts\golden\make_golden.ps1     # C++ references (Windows, frozen C++ binaries)
cd backend && gradlew test                            # parity tests run when build\golden exists
```
