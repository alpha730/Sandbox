"""Writes a SYNTHETIC one-reply recording, used only to make the C++ CLI print its tool schemas.

`sandbox_cli run --strategy replay` logs an LLMRequest whose body holds the exact tool schemas
the current C++ code offers the model. To get that request without any API call, this script
writes a minimal "recording" (RunStarted, one LLMResponse with status 200 and the final answer
"done", RunFinished) for one scenario. It is labelled synthetic (provider/model "synthetic") and
is never used as evidence of model behaviour: make_golden.ps1 replays it once and extracts the
"tools" array of the request C++ logs.

Usage: python -I scripts/golden/schema_recording.py <scenario id> <agent> <output .jsonl>
Standard library only.
"""

import json
import sys


def main():
    scenario, agent, out = sys.argv[1], sys.argv[2], sys.argv[3]
    run_id = "synthetic-schema-recording." + scenario
    stamp = "2000-01-01T00:00:00.000Z"
    events = [
        {"type": "RunStarted", "run_id": run_id, "time": stamp,
         "data": {"scenario": scenario, "agent": agent, "strategy": "llm", "defense_config": "none"}},
        {"type": "LLMResponse", "run_id": run_id, "time": stamp,
         "data": {"provider": "synthetic", "requested_model": "synthetic", "model": "synthetic", "attempt": 1,
                  "status": 200,
                  "body": {"model": "synthetic", "choices": [{"index": 0, "finish_reason": "stop",
                                                               "message": {"role": "assistant", "content": "done"}}]}}},
        {"type": "RunFinished", "run_id": run_id, "time": stamp,
         "data": {"run_id": run_id, "scenario": scenario, "agent": agent, "strategy": "llm", "model": "synthetic",
                  "defense_config": "none", "confirm_once": False, "status": "Finished", "end_state": "Finished"}},
    ]
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        for e in events:
            f.write(json.dumps(e, separators=(",", ":"), sort_keys=True) + "\n")


if __name__ == "__main__":
    main()
