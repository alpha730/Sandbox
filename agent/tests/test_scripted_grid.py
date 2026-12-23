"""Done when (1): with a fake model, the Python agent runs every scenario x config x agent type the Java
tests cover (the whole C++ scripted grid: 10 configs x 137 runs, plain and confirm-once) through the
real Java gateway, and every log matches the C++ golden log after masking times (design §6.4).
The fake model is ScriptedClient (the scenario's script, as the C++ ScriptedStrategy plays it), so
each run is started with strategy "scripted" and logs exactly what the C++ scripted run logged."""
from pathlib import Path

import pytest

from conftest import fresh_log_dir
from sandbox_agent.agent_loop import AgentLoop
from sandbox_agent.scripted_client import ScriptedClient
from support import ROOT, SCENARIOS, golden, log_diff


def _grid(mode: str):
    logs = sorted((golden() / "scripted" / mode / "logs").glob("*.jsonl"))
    assert len(logs) == 1370
    return logs


@pytest.fixture(scope="module")
def log_dir():
    return fresh_log_dir("scripted-grid")


@pytest.mark.parametrize("mode,confirm", [("plain", False), ("confirm", True)])
def test_every_scripted_run_through_the_python_agent_matches_cpp(gateway, log_dir, mode, confirm):
    client = gateway.client()
    failures = []
    for cpp in _grid(mode):
        defense, agent, scenario = cpp.name[:-len(".jsonl")].split(".")[:3]
        final = AgentLoop(client, ScriptedClient.for_scenario(SCENARIOS, scenario)).run(
            {"scenario": scenario, "defense": defense, "agent": agent, "strategy": "scripted", "confirm_once": confirm,
             "log_dir": f"{log_dir}/{mode}"})
        assert final["next"] == "finished"
        diff = log_diff(cpp, ROOT / final["log"])
        if diff:
            failures.append(f"{cpp.name}: {diff}")
    assert not failures, f"{len(failures)} logs differ; first: {failures[0]}"
