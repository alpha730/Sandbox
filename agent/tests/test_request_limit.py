"""The provider's request count (Phase 6; not in C++): RequestAllowance's refill arithmetic, GroqClient
waiting for a request instead of sending into a 429, the worst-case wait before a run (logged as a
RateLimitWait when the run begins), seeding from the logs, and ExperimentDriver waiting before it
starts a run. Fake clocks and a mock transport only; no network."""
import pytest

from sandbox_agent.experiment_driver import ExperimentDriver
from sandbox_agent.llm_error import LLMError
from sandbox_agent.pacer_wait import PacerWait
from sandbox_agent.request_allowance import MARGIN_MS, RequestAllowance
from sandbox_agent.scripted_client import ScriptedClient
from test_experiment_driver import FakeGateway
from test_groq_client import MESSAGES, TOOLS, Server, make, reply_body

INTERVAL_MS = 864_000  # Groq, Phase 6: limit 100, one request back every 14m24s


def limits(remaining, reset, limit="100"):
    return {"x-ratelimit-limit-requests": limit, "x-ratelimit-remaining-requests": str(remaining), "x-ratelimit-reset-requests": reset}


def test_the_allowance_refills_one_request_per_interval():
    a = RequestAllowance()
    assert a.wait(0.0, 50, "this run") == PacerWait(0, "")  # nothing known yet: no wait
    a.record(0.0, 100, 19, 81 * INTERVAL_MS)  # "19h26m24s" with 19 left, as logged on 24 Dec
    assert a.available(0.0) == 19
    assert a.available(864.0) == 20 and a.available(10 * 86400.0) == 100
    w = a.wait(0.0, 25, "this run")
    assert w.delay_ms == 6 * INTERVAL_MS + MARGIN_MS
    assert w.reason == "the server's request count: this run needs 25, 19 of 100 left"
    assert a.wait(3 * 864.0, 25, "this run").delay_ms == 3 * INTERVAL_MS + MARGIN_MS
    assert a.wait(0.0, 19, "this run").delay_ms == 0
    with pytest.raises(LLMError, match="more than the server's limit of 100"):
        a.wait(0.0, 101, "this run")


def test_without_a_limit_header_the_wait_lasts_until_the_full_reset():
    a = RequestAllowance()
    a.record(0.0, 0, 0, 90_000)
    assert a.wait(30.0, 1, "the next request").delay_ms == 60_000 + MARGIN_MS


def test_the_client_waits_for_a_request_instead_of_sending_into_a_429():
    server = Server((200, reply_body(), limits(0, "24h0m0s")), (200, reply_body("Second."), limits(0, "24h0m0s")))
    client, sink, slept = make(server, min_delay_ms=0)
    client.complete(MESSAGES, TOOLS)
    assert client.complete(MESSAGES, TOOLS).content == "Second."
    assert len([r for r in server.requests if r.url.path.endswith("/completions")]) == 2  # no 429 in between
    waits = [d for t, d in sink.events if t == "RateLimitWait"]
    assert waits == [{"wait_ms": INTERVAL_MS + MARGIN_MS, "reason": "the server's request count: the next request needs 1, 0 of 100 left"}]
    assert (INTERVAL_MS + MARGIN_MS) / 1000.0 in slept


def test_the_worst_case_wait_before_a_run_is_logged_when_the_run_begins():
    server = Server((200, reply_body(), limits(3, "23h16m48s")))  # 97 to refill
    client, sink, _ = make(server)
    client.complete(MESSAGES, TOOLS)
    w = client.wait_before_run(12)  # 12 planning calls + 2 format retries
    assert w.delay_ms == 11 * INTERVAL_MS + MARGIN_MS and "this run needs 14, 3 of 100 left" in w.reason
    client.note_waited(w)
    client.begin_run({})
    assert sink.events[-1] == ("RateLimitWait", {"wait_ms": w.delay_ms, "reason": "before the run started: " + w.reason})
    client.begin_run({})
    assert sum(1 for t, _ in sink.events if t == "RateLimitWait") == 1  # logged once


def test_seeding_from_the_logs_counts_the_time_since_that_reply():
    client, _, _ = make(Server())
    client.seed_rate_limits({"found": True, "age_ms": 2 * INTERVAL_MS, "headers": limits(0, "24h0m0s")})
    assert client.wait_before_run(2).delay_ms == 2 * INTERVAL_MS + MARGIN_MS  # 4 needed, 2 refilled already
    client.seed_rate_limits({"found": False})
    assert client.wait_before_run(2).delay_ms > 0  # nothing new: the earlier count stays


class RequestLimitedClient(ScriptedClient):
    def __init__(self):
        super().__init__([])
        self.asked, self.noted = [], []

    def wait_before_run(self, planning_calls):
        self.asked.append(planning_calls)
        return PacerWait(5000, "the server's request count: this run needs 14, 2 of 100 left") if len(self.asked) == 1 else PacerWait(0, "")

    def note_waited(self, wait):
        self.noted.append(wait)


def test_the_driver_waits_for_the_request_count_before_starting_a_run():
    gw = FakeGateway([])
    plans = gw.plans
    gw.plans = lambda body: {"runs": [dict(r, max_planning_calls=12) for r in plans(body)["runs"]]}
    client, slept, said = RequestLimitedClient(), [], []
    out = ExperimentDriver(gw, lambda spec: client, sleep=slept.append, say=said.append).run({"defenses": ["none"]}, {})
    assert [s.skipped for s in out] == [True, False] and len(gw.started) == 1
    assert client.asked == [12, 12] and slept == [5.0] and len(client.noted) == 1
    assert "none.workspace.b.r1: waiting 5 s for the server's request count: this run needs 14, 2 of 100 left." in said
