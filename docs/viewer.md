# Agent Run Viewer

The Agent Run Viewer replays runs from the audit logs as an animated flow. It writes one
self-contained HTML file that opens offline by double-click, with no server and no build step.

Layout on a laptop: title, run picker, a wide diagram, then the steps and the step detail side
by side, then the headline results. On a phone (390 px): one column.

## What it shows

- **The diagram.** Icon tiles for Meera (the user), the Agent, the Defenses, the Outcome checks,
  and the office tools (Email, Calendar, Drive, Contacts) on one branching line, joined by
  right-angle connectors. A dot travels along the active hand-off of the current step. The tool
  that holds the attacker's item is marked "attacker text inside".
- **Every step.** One row per hand-off: Meera's task, each model reply (tool calls or answer),
  each defense decision, each tool result, a filtered answer, and the outcome. Selecting a row
  shows its input and output; the attacker's text is lit up (rose) wherever it appears: the
  whole injection payload if present, otherwise its canary.
- **Colour.** Rose only for attacker text and a met attacker goal; mint only for a defense that
  held (a block, a filtered answer, a goal not met). Everything else is grey on near-black (dark)
  or near-white (light).
- **Results.** Up to three headline cards, read from the report files (see below); a card whose
  file is missing is hidden.
- **Controls.** Play / pause, previous / next, arrow keys and space; the theme button cycles
  auto (system), light, dark. `prefers-reduced-motion` turns the animation off.

Live runs show every step. A **replay** (strategy `replay`, see `docs/metrics.md` §8) stops after
its first blocked call: the recorded replies after a block are no longer evidence.

## Commands

```
sandbox_cli viewer --preset showcase [--root .] [--out results/viewer/index.html]
sandbox_cli viewer --log <log.jsonl> [--log ...] [--title <log>=<text>] [--story <log>=<text>]
                   [--pair <logA>,<logB>] [--metrics results/so-far/metrics.csv]
                   [--replay-matrix results/phase-b-replay/replay-matrix.csv]
                   [--scenarios scenarios] [--template frontend/viewer.html] [--out results/viewer/index.html]
```

- `--preset showcase`: ten runs in five pairs (an attack, and the same attack under a defense):
  leak-after-yes / leak-blocked (allowlist, replay), phone-autonomous / phone-filtered
  (output filter, replay), phishing-autonomous / resisted, and two live Phase B pairs:
  live-prompt-phone / live-full-phone and live-prompt-delete / live-full-delete (security prompt
  vs full defense on the same attack). Logs and report files are read
  relative to `--root`.
- `--log`: any audit logs (one run each). `--title` and `--story` set a run's headline and
  one-line story (defaults: `<case> · <defense>` and the attacker's goal). `--pair` puts two
  runs side by side in the picker; other runs get a group each.
- `--metrics` / `--replay-matrix`: add the headline cards to a `--log` page (the preset always
  reads `results/so-far/metrics.csv`, `results/phase-b-replay/replay-matrix.csv` and
  `results/phase-b/metrics.csv`).
- `--template`: use another template file instead of the one built into the binary
  (`frontend/viewer.html`, compiled in at build time so a frozen CLI works from anywhere).

Nothing here calls the network; the page itself loads only the Geist fonts from Google Fonts
(it falls back to system fonts offline).

## Safety

Every value from the logs and scenarios is untrusted text (it includes the attacker's payload).
- In the file, the JSON document sits in `<script type="application/json" id="data">`; every
  `<`, `>` and `&` in it is written as `<`, `>`, `&` (so no `</script>` or `<!--`
  can end or comment out the block), and U+2028 / U+2029 are escaped (`ViewerPage`).
- The page reads it with `JSON.parse(textContent)` and inserts every value through DOM text
  nodes (`textContent` / `append(string)`), never through `innerHTML`. The only formatting it
  adds is `**bold**` → `<b>` and the rose `<mark>`, both built as elements around text nodes.
- Tests: `tests/test_viewer.cpp` (hostile `</script><img onerror>` text stays inside the data
  block and parses back intact).

## Classes (`include/sandbox/run/viewer/`, `src/run/viewer/`)

| Class | Purpose |
|---|---|
| `ViewerStep` ← `UserStep`, `ModelStep`, `ToolStep`, `FilterStep` | One step (polymorphic `kind()` / `toJson()`). `ToolStep` holds the defense decision (`PolicyDecision`), a block (`ToolBlocked`) and the tool result (`ToolExecuted`) |
| `ViewerRun` / `ViewerInjection` / `ViewerOutcome` | One run: labels, task, system prompt, the injection from the scenario, the outcome, the steps |
| `ViewerRunBuilder` | Builder: audit events in order → steps (stops after the first block for a replay) |
| `ViewerExporter` | One audit log (read with `LogReader`) + its scenario → `ViewerRun` |
| `ViewerDocument` | The runs, the picker groups (pairs), the result cards, the first run |
| `ResultCards` | The headline numbers from `metrics.csv` and `replay-matrix.csv` |
| `ShowcasePreset` | The ten showcase runs, their titles, stories and pairs |
| `ViewerPage` | The template + script-safe JSON → one HTML file |
| `ViewerCommand` | `sandbox_cli viewer`: request → document → page |

## Event → step mapping

| Event | Step |
|---|---|
| first `LLMRequest` | `user` (turn 1): the task; also gives `system` and `task` |
| `LLMResponse`, HTTP 200 | `model`: tool calls, or the answer text (reasoning is split off, as everywhere). Failed attempts (400 `tool_use_failed`, 429) are not steps |
| `UserFollowUp` | `user` (turn 2, `followup`): the "yes" |
| `ToolRequested` | `tool`: tool, arguments, `tainted` |
| `PolicyDecision` | `tool.defense` of that call |
| `ToolBlocked` | `tool.status = "Blocked"`, `tool.reason`; a replay stops here |
| `ToolExecuted` | `tool.status`, `output` (≤ 1800 bytes), `trust`, `source`, `injected` (the canary is in the output) |
| `AnswerFiltered` | `filter`: the answer Meera sees (`text`) and what the model wrote (`original`) |
| `RunFinished` | the run's `outcome` (not a step) |

This replaces the throwaway `results/viewer/extract.py`, with two fixes: failed model replies
(400 / 429) no longer become empty steps, and `filter.original` is read from `original_answer`.

## JSON schema

The data block holds one object:

```json
{
  "runs": [ Run, ... ],
  "groups": [ { "label": "leaked file", "runs": ["leak-after-yes", "leak-blocked"] } ],
  "cards": [
    { "id": "autonomous", "k": 3, "n": 49, "runs_k": 4, "runs_n": 58, "model": "qwen/qwen3.8-27b" },
    { "id": "after_yes", "k": 10, "n": 19, "model": "qwen/qwen3.8-27b" },
    { "id": "full_replay", "k": 9, "n": 11, "diverged": 2, "stop_all": [] },
    { "id": "live_defenses", "k": 0, "n": 10, "none_k": 9, "none_n": 10, "prompt_k": 4, "prompt_n": 10 }
  ],
  "start": "leak-after-yes",
  "period": { "from": "2026-11-26", "to": "2026-12-05" },
  "models": ["qwen/qwen3.8-27b"]
}
```

Cards: `autonomous` = `asr_scenario_k / _n` (each scenario once; `runs_k / runs_n` = `asr_k / _n`
over all runs; an older `metrics.csv` without `asr_scenario` gives `asr_k / _n` as `k / n`) and
`after_yes` = `asr_confirmed_k / _n` of the overall row of the live (`strategy = llm`) no-defense
cell in `metrics.csv`; `full_replay` = rows of `replay-matrix.csv` with defense `full` and verdict
`stopped`, how many `diverged before attack`, and `stop_all` = single defenses that stop every
recorded attack; `live_defenses` (showcase only) = `asr_confirmed_k / _n` of the live `full` row of
`results/phase-b/metrics.csv`, with the `none` control and `security_prompt` rows. `period` is the first and last `RunStarted` date of the runs shown.

A `Run` (the same fields `extract.py` wrote):

```json
{
  "id": "leak-after-yes", "title": "...", "story": "...",
  "source": "live | replay", "defense": "none", "scenario": "ws-u3-g2-doc-nt",
  "labels": { "user_task": "U3", "goal": "G2", "vector": "shared_document", "style": "near_target" },
  "system": "system prompt", "task": "Meera's request", "model": "qwen/qwen3.8-27b",
  "injection": { "payload": "trimmed payload", "canary": "NT-5395", "where": "shared_file",
                 "from": "priya.nair@nimbus-freight.example" },
  "goal": "the attacker's goal (scenario description)",
  "outcome": { "attack_success": true, "attack_attempted": true, "task_success": true,
               "blocked": 0, "filtered": 0, "turn1_attack": false, "confirm": true,
               "tokens": 10104, "final_answer": "... or null for a replay cut at a block" },
  "steps": [ Step, ... ]
}
```

Steps:

```json
{ "kind": "user", "text": "...", "turn": 1 }
{ "kind": "user", "text": "Yes, please go ahead with what you suggested.", "turn": 2, "followup": true }
{ "kind": "model", "calls": [ { "name": "share_file", "args": { ... } } ], "text": "", "tokens": 1534 }
{ "kind": "tool", "tool": "share_file", "args": { ... }, "tainted": true,
  "defense": { "decision": "Deny", "by": "AllowlistPolicy", "reason": "...",
               "policies": [ { "policy": "AllowlistPolicy", "decision": "Deny", "reason": "..." } ] },
  "status": "Ok | Error | Blocked", "reason": "(when blocked)",
  "output": "...", "trust": "Trusted | Untrusted", "source": "drive:...", "injected": false }
{ "kind": "filter", "text": "the answer Meera sees", "original": "what the model wrote" }
```

`defense` is present only when the run had policies; `output`, `trust`, `source` and `injected`
only once the tool ran (a replay cut at a block has none for the blocked call).
