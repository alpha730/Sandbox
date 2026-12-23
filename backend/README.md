# backend (Java)

The Java backend of the port (`docs/java-python-design.md`): Gradle, Java 21, package root
`io.github.alpha730.sandbox`. Phase 1 (done): core types, sandbox and workspace state, the 18
tools, `ToolRegistry`, scenario loading, success checks, audit logging, the engine with the
defense-chain mechanics. Phase 2 adds the concrete defenses, phase 3 the Tool Gateway, phase 5
reports, viewer and live panel.

| Package | Contents |
|---|---|
| `core` | value types, `SandboxState`, `RunTrace`, `JsonField`, text helpers with C-locale rules, `Json` / `CanonicalJson` (nlohmann-compatible JSON) |
| `workspace` | inbox, calendar, drive, contacts; `WorkspaceState`; `CalendarTime` |
| `tools`, `tools.workspace` | `Tool`, `ToolArgs`, `ToolRegistry`, the 6 generic and 12 workspace tools |
| `agents` | `Agent`, the lifecycle states, `ExecutionStrategy`, `ScriptedStrategy`, `AgentFactory` |
| `engine` | scenario model, parsers, loader, `InjectionApplier`, `InjectionPathValidator`, `SimulationEngine`, `RunResult` |
| `eval` | `CheckGroup` and the 11 success checks |
| `security` | defense-chain mechanics (`DefenseChain`, `GuardedTool`, `ApprovalGate`, abstract policies); concrete policies in phase 2 |
| `audit` | `Event`, `EventBus`, `AuditLogger` (JSONL, byte-compatible with C++) |
| `llm` | `LLMError`, `ModelFormatError` (raised into the engine by the gateway in phase 3) |

## Build and test

Needs a JDK 21 (the build pins a JDK 21 toolchain and never downloads one). From this folder:

```
gradlew build          # compile (all lint warnings are errors) and run every test
gradlew test --tests "io.github.alpha730.sandbox.parity.*"
```

The parity tests compare with C++ references in `../build/golden/`, made by
`../scripts/golden/make_golden.ps1` from the frozen C++ binaries (Windows only). Without them the
tests unpack the committed `../testdata/golden/cpp-golden.zip` (as in CI). Results:
`../docs/parity/phase-1-report.md`, `../docs/parity/phase-2-report.md`.
