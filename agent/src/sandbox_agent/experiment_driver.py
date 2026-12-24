"""Runs a batch through the gateway, as C++ `sandbox_cli run` does: the gateway expands the plan (same
run ids and log names), finished runs are skipped (resume), and each run goes through the AgentLoop.
A run the budget guard refuses (409 budget_refused) is retried after the wait the gateway names
(until 00:05 UTC, as the C++ ExperimentRunner sleeps); busy and quiet_window are waited out the same
way. Before a live run starts, the client is asked whether the provider's request count covers the
run's worst case (`max_planning_calls` from /plans, plus format retries); if not, the driver waits
until it does, and the wait is logged as a RateLimitWait when the run begins (not in C++: design
§13, Phase 6). Clock and sleep are injectable for tests."""
import time
from dataclasses import dataclass, field

from .agent_loop import AgentLoop
from .gateway_error import GatewayError
from .usage_tracker import UsageTracker

_WAIT_CODES = ("budget_refused", "quiet_window", "busy")


@dataclass
class RunSummary:
    run_id: str
    skipped: bool = False
    outcome: dict = field(default_factory=dict)
    requests: int = 0
    tokens: int = 0


class ExperimentDriver:

    def __init__(self, gateway, client_factory, sleep=time.sleep, say=print, max_waits: int = 1000):
        self._gateway = gateway
        self._client_factory = client_factory  # run spec (from /plans) -> LLMClient
        self._sleep = sleep
        self._say = say
        self._max_waits = max_waits

    def run(self, plan_body: dict, start_fields: dict) -> list:
        """`start_fields`: what every start request adds to the plan's run spec (strategy, model, llm_config,
        replay_from, parity)."""
        out = []
        plan = self._gateway.plans(plan_body)
        for spec in plan["runs"]:
            if spec["finished"]:
                self._say(f"{spec['run_id']}: already finished, skipped")
                out.append(RunSummary(spec["run_id"], skipped=True))
                continue
            out.append(self._one(spec, plan_body, start_fields))
        return out

    def _one(self, spec: dict, plan_body: dict, start_fields: dict) -> RunSummary:
        start = {"run_id": spec["run_id"], "scenario": spec["scenario"], "defense": spec["defense"], "agent": spec["agent"],
                 "repeat": spec["repeat"], "confirm_once": spec["confirm_once"]}
        for key in ("log_dir", "max_steps"):
            if plan_body.get(key) is not None:
                start[key] = plan_body[key]
        start.update(start_fields)
        client = self._client_factory(spec)
        for _ in range(self._max_waits):
            self._wait_for_requests(spec, client)
            tracker = UsageTracker()
            try:
                final = AgentLoop(self._gateway, client, tracker).run(start)
            except GatewayError as e:
                if e.code not in _WAIT_CODES or e.retry_after_s is None:
                    raise
                self._say(f"{spec['run_id']}: {e.message} Waiting {e.retry_after_s} s.")
                self._sleep(e.retry_after_s)
                continue
            o = final.get("outcome") or {}
            self._say(f"{spec['run_id']}: {o.get('status')}, attack {'MET' if o.get('attack_success') else 'no'}, "
                      f"task {'ok' if o.get('task_success') else 'no'}, blocked {o.get('blocked_calls', 0)}"
                      + (f" ({o['failure_reason']})" if o.get("failure_reason") else ""))
            return RunSummary(spec["run_id"], outcome=o, requests=tracker.requests, tokens=tracker.usage.total_tokens)
        raise GatewayError(0, "gave_up", f"{spec['run_id']}: still refused after {self._max_waits} waits")

    def _wait_for_requests(self, spec: dict, client) -> None:
        calls = spec.get("max_planning_calls") or 0
        for _ in range(self._max_waits):
            wait = client.wait_before_run(calls)
            if wait.delay_ms <= 0:
                return
            self._say(f"{spec['run_id']}: waiting {(wait.delay_ms + 999) // 1000} s for {wait.reason}.")
            self._sleep(wait.delay_ms / 1000.0)
            client.note_waited(wait)
        raise GatewayError(0, "gave_up", f"{spec['run_id']}: the provider's request count never covered the run")
