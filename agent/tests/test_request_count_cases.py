"""The shared request-count cases (testdata/request-count-cases.json), also run by the Java
RequestCountTest: the Python guard (RequestAllowance with the client's header parsing) and the Live
page's Java estimate must give the same numbers (docs/frontend-design.md §4). No network."""
import json
from pathlib import Path

import pytest

from sandbox_agent.groq_client import _atoll
from sandbox_agent.llm_error import LLMError
from sandbox_agent.request_allowance import RequestAllowance
from sandbox_agent.retry_policy import RetryPolicy

CASES = json.loads((Path(__file__).resolve().parents[2] / "testdata" / "request-count-cases.json").read_text(encoding="utf-8"))


def allowance(headers: dict) -> RequestAllowance:
    """As GroqClient records a reply's headers (at time 0)."""
    a = RequestAllowance()
    if "x-ratelimit-remaining-requests" in headers:
        reset = RetryPolicy.parse_duration(headers.get("x-ratelimit-reset-requests", "")) or 0
        a.record(0.0, _atoll(headers.get("x-ratelimit-limit-requests", "0")), _atoll(headers["x-ratelimit-remaining-requests"]), int(reset))
    return a


@pytest.mark.parametrize("case", CASES["cases"], ids=lambda c: c["name"])
def test_the_shared_request_count_case(case):
    a = allowance(case["headers"])
    now = case["age_ms"] / 1000.0
    available = a.available(now)
    assert (None if available < 0 else available) == case["available"]
    if case["wait_ms"] is None:
        with pytest.raises(LLMError, match="more than the server's limit"):
            a.wait(now, case["needed"], "this run")
    else:
        assert a.wait(now, case["needed"], "this run").delay_ms == case["wait_ms"]


@pytest.mark.parametrize("case", CASES["durations"], ids=lambda c: repr(c["text"]))
def test_the_shared_duration_case(case):
    assert RetryPolicy.parse_duration(case["text"]) == case["ms"]
