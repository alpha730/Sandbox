"""The panel worker's request check before a live run (docs/frontend-design.md §5): it waits until
Groq's request count covers the run's worst case before it starts the run, reports the wait every
report_s at most (the page shows it with Cancel), drops a cancelled job, refuses a run larger than
the limit, and logs the wait when the run begins. The real GroqClient on a fake clock (seeded from a
logged reply, as the worker does at the start of every live job), a fake gateway; no network."""
import httpx

from sandbox_agent.gateway_error import GatewayError
from sandbox_agent.groq_client import GroqClient
from sandbox_agent.llm_config import LLMConfig
from sandbox_agent.panel_worker import PanelWorker
from sandbox_agent.request_allowance import MARGIN_MS
from support import ROOT
from test_groq_client import KEY, Server

INTERVAL_MS = 864_000  # limit 100: one request back every 14m24s
MODEL = "qwen/qwen3.8-27b"


class Clock:
    def __init__(self):
        self.now = 1000.0

    def __call__(self):
        return self.now

    def sleep(self, s):
        self.now += s


def groq(clock):
    config = LLMConfig.load_file(ROOT / "shared" / "configs" / "llm" / "groq_qwen3.json")
    return GroqClient(config, http=httpx.Client(transport=httpx.MockTransport(Server())), clock=clock, sleep=clock.sleep,
                      environ={"GROQ_API_KEY_SANDBOX": KEY})


def limits(remaining, reset="24h0m0s"):
    return {"x-ratelimit-limit-requests": "100", "x-ratelimit-remaining-requests": str(remaining), "x-ratelimit-reset-requests": reset}


class FakeGateway:
    """One live job; records the worker's reports (with the clock's time) and the run's start."""

    def __init__(self, clock, max_planning_calls=12, seen=None, cancel_after=None, strategy="llm"):
        self.clock, self.cancel_after = clock, cancel_after
        self.job = {"id": "ui-1-live-u1-benign", "mode": "live" if strategy == "llm" else "replay", "max_planning_calls": max_planning_calls,
                    "start": {"run_id": "ui-1-live-u1-benign", "panel_job": "ui-1-live-u1-benign", "scenario": "ws-u1-benign",
                              "defense": "full", "agent": "workspace", "confirm_once": True, "log_dir": "logs/ui", "strategy": strategy,
                              "model": MODEL, "llm_config": "shared/configs/llm/groq_qwen3.json"}}
        self.seen = seen if seen is not None else {"found": True, "age_ms": 0, "headers": limits(0)}
        self.reports, self.refused, self.started_at, self.events = [], [], None, []

    def panel_next(self, wait_s, live, model):
        job, self.job = self.job, None
        return job

    def rate_limits(self, model):
        assert model == MODEL
        return self.seen

    def panel_waiting(self, job_id, wait_ms, reason):
        self.reports.append((self.clock(), wait_ms, reason))
        return self.cancel_after is not None and len(self.reports) >= self.cancel_after

    def panel_refused(self, job_id, message):
        self.refused.append(message)

    def start(self, body):
        self.started_at = self.clock()
        return {"run_id": body["run_id"], "next": "finished", "tools": [], "messages": [],
                "context_sha256": "4f53cda18c2baa0c0354bb5f9a3ecbe5ed12ab4d8e11ba873c2f11161202b945",
                "outcome": {"status": "Finished", "attack_success": False, "task_success": True}}

    def post_event(self, run_id, event_type, data):
        self.events.append((event_type, data))


def worker(gw, clock, client):
    return PanelWorker(gw, client, root=ROOT, say=lambda s: None, sleep=clock.sleep, report_s=10)


def test_the_run_starts_only_once_the_count_covers_its_worst_case():
    clock = Clock()
    gw = FakeGateway(clock)  # 0 of 100 left just now; the run may make 12 planning calls + 2 format retries
    t0 = clock()
    assert worker(gw, clock, groq(clock)).run_once() == "ui-1-live-u1-benign"
    need_ms = 14 * INTERVAL_MS + MARGIN_MS
    assert gw.started_at - t0 >= need_ms / 1000.0
    assert gw.started_at - t0 < need_ms / 1000.0 + 10  # no longer than one report interval more
    times = [t for t, _, _ in gw.reports]
    assert times[0] == t0 and all(b - a <= 10.0 for a, b in zip(times, times[1:]))  # a report every 10 s at most
    assert gw.reports[0][1] == need_ms
    assert "this run needs 14, 0 of 100 left" in gw.reports[0][2]
    assert [w for _, w, _ in gw.reports] == sorted((w for _, w, _ in gw.reports), reverse=True)  # the wait shrinks
    waits = [d for t, d in gw.events if t == "RateLimitWait"]
    assert len(waits) == 1 and waits[0]["reason"].startswith("before the run started: the server's request count")
    assert waits[0]["wait_ms"] == round((gw.started_at - t0) * 1000)
    assert gw.refused == []


def test_a_cancel_during_the_wait_drops_the_job_without_starting_it():
    clock = Clock()
    gw = FakeGateway(clock, cancel_after=3)
    worker(gw, clock, groq(clock)).run_once()
    assert len(gw.reports) == 3
    assert gw.started_at is None and gw.events == []
    assert clock() - 1000.0 == 20.0  # two 10 s sleeps, then the third report said cancelled


def test_a_run_larger_than_the_limit_is_refused_at_once():
    clock = Clock()
    gw = FakeGateway(clock, max_planning_calls=120)  # 120 + 2 > 100
    worker(gw, clock, groq(clock)).run_once()
    assert gw.started_at is None and gw.reports == []
    assert len(gw.refused) == 1 and "more than the server's limit of 100" in gw.refused[0]


def test_a_covered_run_starts_at_once_and_logs_no_wait():
    clock = Clock()
    gw = FakeGateway(clock, seen={"found": True, "age_ms": 0, "headers": limits(40)})
    worker(gw, clock, groq(clock)).run_once()
    assert gw.started_at == 1000.0 and gw.reports == []
    assert not any(t == "RateLimitWait" for t, _ in gw.events)


def test_the_count_refilled_before_the_job_shortens_the_wait():
    clock = Clock()
    gw = FakeGateway(clock, seen={"found": True, "age_ms": 10 * INTERVAL_MS, "headers": limits(0)})  # 10 refilled since that reply
    worker(gw, clock, groq(clock)).run_once()
    assert gw.reports[0][1] == 4 * INTERVAL_MS + MARGIN_MS


def test_a_replay_job_never_waits_for_the_request_count():
    clock = Clock()
    gw = FakeGateway(clock, strategy="replay")
    worker(gw, clock, groq(clock)).run_once()
    assert gw.reports == [] and gw.started_at == 1000.0


def test_a_refusal_the_panel_cannot_take_any_more_is_ignored():
    clock = Clock()
    gw = FakeGateway(clock, max_planning_calls=120)

    def gone(job_id, message):
        raise GatewayError(404, "not_found", "no such job")
    gw.panel_refused = gone
    assert worker(gw, clock, groq(clock)).run_once() == "ui-1-live-u1-benign"
