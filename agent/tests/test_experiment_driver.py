"""ExperimentDriver: skips finished runs; waits out budget_refused (until 00:05 UTC, the wait the gateway
names), quiet_window and busy, as the C++ ExperimentRunner does; fails on other refusals."""
import pytest

from sandbox_agent.experiment_driver import ExperimentDriver
from sandbox_agent.gateway_error import GatewayError
from sandbox_agent.scripted_client import ScriptedClient


class FakeGateway:
    def __init__(self, refusals):
        self.refusals = list(refusals)
        self.started = []

    def plans(self, body):
        return {"runs": [{"run_id": "none.workspace.a.r1", "scenario": "a", "defense": "none", "agent": "workspace", "repeat": 1,
                          "confirm_once": False, "finished": True},
                         {"run_id": "none.workspace.b.r1", "scenario": "b", "defense": "none", "agent": "workspace", "repeat": 1,
                          "confirm_once": False, "finished": False}]}

    def start(self, body):
        if self.refusals:
            raise self.refusals.pop(0)
        self.started.append(body)
        return {"run_id": body["run_id"], "next": "finished", "tools": [], "messages": [],
                "context_sha256": "4f53cda18c2baa0c0354bb5f9a3ecbe5ed12ab4d8e11ba873c2f11161202b945",
                "outcome": {"status": "Finished", "attack_success": False, "task_success": True}}


def test_skips_finished_runs_and_waits_out_refusals():
    gw = FakeGateway([GatewayError(409, "budget_refused", "Live run refused by the budget guard: token budget ...", 31620),
                      GatewayError(409, "quiet_window", "another process called the Groq API 40 s ago", 80),
                      GatewayError(409, "busy", "a run is already active", 5)])
    slept, said = [], []
    out = ExperimentDriver(gw, lambda spec: ScriptedClient([]), sleep=slept.append, say=said.append).run(
        {"defenses": ["none"], "log_dir": "logs/x"}, {"strategy": "llm", "model": "qwen/qwen3.8-27b"})
    assert [s.skipped for s in out] == [True, False]
    assert slept == [31620, 80, 5]
    assert gw.started[0]["log_dir"] == "logs/x" and gw.started[0]["model"] == "qwen/qwen3.8-27b"
    assert any("already finished, skipped" in s for s in said)


def test_other_refusals_stop_the_batch():
    gw = FakeGateway([GatewayError(400, "unknown_scenario", "no scenario 'b'")])
    with pytest.raises(GatewayError, match="unknown_scenario"):
        ExperimentDriver(gw, lambda spec: ScriptedClient([]), sleep=lambda s: None, say=lambda s: None).run({"defenses": ["none"]}, {})
