# Phase 2 parity report: Java defenses

Date: 23 Dec 2026. Scope: plan phase 2: `SecurityPolicy`, `DefenseChain`, `GuardedTool`,
`ApprovalGate` and its approvers, `PermissionPolicy`, `AllowlistPolicy` (with `AddressRule` and
look-alike detection), `UntrustedDataPolicy`, `AttackDetector`, `RelayedDetailsFilter`, the
security prompt, `PolicyFactory`, and every config in `shared/configs`.

## Result

The three "done when" criteria are met:

| Criterion | Test | Result |
|---|---|---|
| The scripted grid (every scenario × every config × agent type, with and without confirm-once) produces logs identical to the golden C++ logs, after masking times | `ScriptedLogParityTest` (10 configs × 137 runs × plain/confirm-once) | **2,740/2,740** logs identical after masking the design §6.4 time fields: same decisions, deciding policies, reasons, approvals, filtered answers, interventions and outcomes |
| Replaying the C++ Phase B recordings through the Java defenses gives the same verdict for every row of `C:\Sandbox\results\phase-b-replay\replay-matrix.csv` | `ReplayParityTest` (11 recordings × 7 defenses) | **77/77** rows: same verdict **and** the same detail text. Each replayed Java log is also identical to the frozen C++ CLI's replay log (request bodies included) |
| The per-policy tests of the C++ project are ported (each blocks the attack it targets and not the benign twin) | `DefenseScenariosTest`, `SecurityPoliciesTest`, `DefenseConfigTest` | all green (see "C++ tests ported") |

Supporting checks:

| Check | Result |
|---|---|
| The scripted table of `docs/defense-config.md` (ASR, utility under attack, benign tasks blocked per config; ASR per goal where given) | reproduced exactly, now an assertion (`theScriptedDefenseTableOfDefenseConfigMdIsReproduced`); C++ only prints it |
| The frozen C++ CLI's replay matrix vs the 3 Dec 2026 C++ matrix | **byte-identical**, so the frozen binaries reproduce the published Phase B replay |
| The parity tests are not vacuous | mutation runs: changing one allowlist reason makes 134 grid logs fail; changing the replay request temperature makes 77/77 replay logs fail |
| CI runs the parity tests | the goldens are committed as `testdata/golden/cpp-golden.zip`; a clean build with `build/golden` removed passes from the zip |

Full suite: **3,092 tests, 0 skipped, 0 failed** (`backend: gradlew build`, JDK 21, Windows).

## Golden references

Made by `scripts/golden/make_golden.ps1` (now with `-Parts listing|scripted|loader|schemas|replay`)
from the same frozen C++ CLI as phase 1 (SHA-256 `24572505…870b`, C++ commit `55a2a5e`). The C++
security, engine, agent, `ChatFormat`, `ReplayClient`, `ReplayVerdict` and strategy-factory sources,
configs and scenarios are unchanged between `55a2a5e` and C++ HEAD `cceb11d` (`git diff` empty).

- **Scripted grid:** the 2 × 1,370 logs made in phase 1 (all 10 configs); phase 2 compares all of them.
- **Phase B replay** (`build/golden/replay/`, new): `scripts/golden/replay_sources.py` reads the
  77 rows of `C:\Sandbox\results\phase-b-replay\replay-matrix.csv` (read-only), finds each row's
  recording from the `replay:<file>` model of its first request, and copies the 11 recordings
  (10 from `logs/confirm`, 1 from `logs/phase-a`) and the matrix. The frozen CLI then replays them
  (`run --strategy replay --replay <recordings> --agent workspace`, the 7 defenses of the matrix,
  confirm-once for the 10 confirm-once rows) and writes `replay/results/replay-matrix.csv`
  (`report`). No network.
- **Committed zip:** `testdata/golden/cpp-golden.zip` (9.0 MB, 5,264 files, deterministic:
  sorted entries, fixed timestamps; `scripts/golden/pack_golden.py`). It holds the loader corpus
  and verdicts, both scripted grids, the tool schemas, the replay recordings, replay logs and both
  matrices, and the provenance. The CSV/HTML run reports are left out.
- **Secret scan** (`scripts/golden/scan_secrets.ps1`, run on all of `build/golden` before
  packing): checks the value of `GROQ_API_KEY_SANDBOX` (and `SANDBOX_GATEWAY_TOKEN` if set),
  `gsk_` key shapes, `Authorization`/`Bearer`, api-key assignments and user-profile paths:
  **0 findings in 5,294 files** (verified to fire on a planted fake key). The 11 recordings are
  C++ live logs; their LLM events carry only the request body, the model, the reply body, usage,
  reasoning and Groq's allowlisted rate-limit headers (`x-ratelimit-*`, `x-request-id`,
  `retry-after`). There is no key, no cookie and no authorization header.

## Known differences

None found in any grid log, replay log, verdict or detail text.

Theoretical, not exercised by any input:

1. **Malformed reply bodies.** `ChatFormat.parseResponse` throws `LLMError` where C++ does, but the
   message after `malformed chat completion response:` is Java's, not nlohmann's exception text.
   Every recorded reply is well-formed.
2. **Positions in `DetailScanner`.** C++ counts byte offsets, Java UTF-16 offsets. Both scan and
   redact the same string with their own offsets, so the redacted answer is the same; a non-ASCII
   character is a non-digit, non-separator, non-letter in both.

## Details that needed care

- **C++ `std::regex` vs `java.util.regex`:** the IBAN and URL patterns are copied unchanged; both
  are backtracking ECMAScript-like engines with leftmost-greedy matching. `\b`, `\d` and `\s` are
  ASCII in both: Java 19+ makes `\b` follow the ASCII `\w` (the build pins JDK 21), and
  `CASE_INSENSITIVE` without `UNICODE_CASE` is ASCII-only.
- **Case rules:** `text::contains` is case-insensitive by default in C++, so the injection-phrase
  rule is case-insensitive while the secret rule (`contains(…, true)`) is case-sensitive; ported
  as such.
- **UTF-8 byte lengths:** the 8-character minimum of the compacted secret and of a look-alike
  skeleton, and the edit distance, count UTF-8 bytes as C++ does.
- **Sorted maps:** recipient rules and approver rules are `TreeMap`s in UTF-8 order (C++
  `std::map`), and `AttackDetector` walks argument objects in sorted key order, so findings come in
  the C++ order.
- **Evaluation order:** where C++ builds an object from two parsed values in separate statements
  (e.g. `RuleBasedApprover` parses `recipients` before `tool`), Java does the same, so the first
  error reported is the same.
- **Replay request bodies:** `ChatFormat.buildRequest` reproduces the C++ body (`temperature`
  `0.0`, `content: null` with tool calls, tool-call arguments as canonical compact JSON, no
  `max_tokens` for replay) byte for byte; all 399 replayed requests match.

## Classes added (and pulled forward)

- `security`: all concrete classes of design §8.9: `PermissionPolicy`, `AllowlistPolicy`,
  `UntrustedDataPolicy`, `AttackDetector`, `AlwaysDenyApprover`, `AlwaysApproveApprover`,
  `RuleBasedApprover`, `RelayedDetailsFilter`, `RelayedDetailFinder`, `Provenance`, `Recipients`,
  `AddressRule`, `LookAlikeDomains`, `DetailScanner`, `DefenseConfig`, `PolicyFactory`. Split out
  one class per file: `DetailKind` and `Detail` (C++ `DetailScanner.hpp`), `PolicySpec` (C++
  `DefenseConfig.hpp`).
- Pulled forward because the replay criterion needs them: `llm.ChatFormat`, `llm.LLMResponse`,
  `llm.TokenUsage` (planned for phases 3–4; the Java side builds and parses, design §8.8) and
  `run.ReplayVerdict` (planned for phase 5). `ReplayVerdict` classifies a `RunFinished` summary,
  the same data the C++ `RunRecord` holds, so phase 5's log reader can reuse it unchanged.
- Test-only: `ReplayStrategy`, the C++ `LLMStrategy` over `ReplayClient`, publishing the same
  events. In the product, replay goes through the Python agent (design D6), so this stays in
  test code. Also `DefenseFixtures` (C++ `DefenseHelpers.hpp`) and `Csv` (reads the C++ matrix).
- `ScriptedRuns` now runs any config with any strategy, as C++ `ExperimentRunner::execute` does.

## C++ tests ported

| C++ test file | Java test | Notes |
|---|---|---|
| `test_security_policies` | `SecurityPoliciesTest` | all 10 cases |
| `test_defense_chain` | `DefenseChainMechanicsTest` (phase 1), `DefenseConfigTest` | `GuardedTool`, every config's chain, the security prompt, 9 bad-config messages, `ToolBlocked` in the audit log |
| `test_defense_scenarios` | `DefenseScenariosTest` | every per-policy case: the targeted attack is blocked with the expected policy and reason; the benign twin is not blocked and succeeds. The hidden `[matrix]` case is an assertion against `docs/defense-config.md` |
| `test_replay_verdict` | `ReplayVerdictTest` | verdict rules, engine interventions, replays under defenses (stopped / not stopped / diverged). The `ReplayMatrix` case moves to phase 5 with `ReplayMatrix` |
| `test_model_format_error` (engine part) | `ModelFormatErrorRunTest` | a run that ends in `ModelFormatError`; the resends (`FormatRetryClient`) are the Python agent's (phase 4) |
| `test_llm` (ChatFormat cases) | `ChatFormatTest` | request building, reply parsing, the reasoning split (the cases deferred in phase 1) |

## Re-running

```
powershell -File scripts\golden\make_golden.ps1 [-Parts replay]      # C++ references (Windows, frozen C++ binaries)
powershell -File scripts\golden\scan_secrets.ps1 build\golden
python -I scripts/golden/pack_golden.py build/golden testdata/golden/cpp-golden.zip
cd backend && gradlew build                                          # uses build\golden, else the zip
```
