"""Done when (2): replaying all 77 Phase B recordings through the Python agent over the gateway gives
logs and verdicts identical to C++. For each row of the C++ replay matrix the agent starts a replay
run (the gateway chooses the recording, as the C++ ReplayStrategyFactory does); the Python
ReplayClient posts each LLMRequest it would send (checked by strict parity against the gateway's
context) and the recorded LLMResponse. The log must equal the frozen C++ CLI's replay log, request
bodies included (P3), and the outcome must give the matrix's verdict and detail."""
import csv
import json

import pytest

from conftest import fresh_log_dir
from sandbox_agent.agent_loop import AgentLoop
from sandbox_agent.replay_client import ReplayClient
from support import ROOT, golden, log_diff, replay_verdict


def _rows():
    replay = golden() / "replay"
    plan = json.loads((replay / "plan.json").read_text(encoding="utf-8"))
    with open(replay / "cpp-phase-b" / "replay-matrix.csv", encoding="utf-8", newline="") as f:
        rows = list(csv.DictReader(f))
    for row in rows:
        confirm = row["recording"] == "confirm-once"
        row["folder"] = next(g["recordings"] for g in plan["groups"] if g["confirm_once"] == confirm and row["scenario"] in g["scenarios"])
    return rows


@pytest.fixture(scope="module")
def log_dir():
    return fresh_log_dir("replay")


def test_every_phase_b_replay_through_the_python_agent_matches_cpp(gateway, log_dir):
    rows = _rows()
    assert len(rows) == 77
    client = gateway.client()
    replay = golden() / "replay"
    failures = []
    for row in rows:
        confirm = row["recording"] == "confirm-once"
        recordings = (replay / "recordings" / row["folder"]).relative_to(ROOT).as_posix()
        final = AgentLoop(client, ReplayClient(root=ROOT)).run(
            {"scenario": row["scenario"], "defense": row["defense"], "agent": "workspace", "strategy": "replay",
             "confirm_once": confirm, "replay_from": [recordings], "log_dir": log_dir})
        assert final["run_id"] == row["run_id"]
        diff = log_diff(replay / "logs" / (row["run_id"] + ".jsonl"), ROOT / final["log"])
        verdict = replay_verdict(final["outcome"])
        if diff:
            failures.append(f"{row['run_id']}: {diff}")
        elif verdict != (row["verdict"], row["detail"]):
            failures.append(f"{row['run_id']}: verdict {verdict}, C++ {(row['verdict'], row['detail'])}")
    assert not failures, f"{len(failures)} rows differ; first: {failures[0]}"
