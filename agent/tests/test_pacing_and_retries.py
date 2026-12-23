"""RequestPacer, TokenWindow, RetryPolicy, RateLimiter (ports of test_request_pacer, test_llm and
test_loops_and_budget). Pure logic with explicit times; no sleeping, no network."""
import pytest

from sandbox_agent.llm_config import LLMConfig
from sandbox_agent.llm_error import LLMError
from sandbox_agent.rate_limiter import RateLimiter
from sandbox_agent.request_pacer import RequestPacer
from sandbox_agent.retry_policy import RetryPolicy
from sandbox_agent.token_window import TokenWindow

T0 = 1000.0


def qwen_like() -> LLMConfig:
    return LLMConfig(input_tokens_per_minute=7000, tokens_per_minute=8000, output_tokens_per_minute=1000, max_tokens=800,
                     est_completion_tokens_per_call=350)


def test_pacer_reserves_max_tokens_against_the_output_limit():
    p = RequestPacer(qwen_like())
    assert p.output_reserve == 800
    assert p.next_wait(T0, 1200).delay_ms == 0
    p.record_reply(T0, 1200, 1350, 150)  # 150 + 800 fits 1000
    assert p.next_wait(T0 + 5, 1200).delay_ms == 0
    p.record_reply(T0 + 10, 1300, 1400, 100)  # 250 + 800 > 1000
    w = p.next_wait(T0 + 12, 1200)
    assert 0 < w.delay_ms <= 49000 and w.reason == "output-token pacing"
    assert p.next_wait(T0 + 61, 1200).delay_ms == 0


def test_pacer_paces_input_and_total_and_follows_the_server():
    p = RequestPacer(qwen_like())
    p.record_reply(T0, 6500, 6600, 100)
    assert p.next_wait(T0 + 1, 1000).delay_ms > 0
    s = RequestPacer(qwen_like())
    s.record_server_tokens(T0, 500, 5000)
    assert s.next_wait(T0, 1000).delay_ms >= 5000
    assert s.next_wait(T0, 1000).reason == "the server's token count"
    assert s.next_wait(T0 + 6, 1000).delay_ms == 0


def test_no_output_limit_no_output_pacing_impossible_requests_fail_fast():
    free = RequestPacer(LLMConfig(input_tokens_per_minute=7000, tokens_per_minute=8000, max_tokens=800))
    assert free.output_reserve == 0
    free.record_reply(T0, 100, 1100, 1000)
    assert free.next_wait(T0 + 1, 100).delay_ms == 0
    p = RequestPacer(qwen_like())
    with pytest.raises(LLMError):
        p.require_fits(8000)
    p.require_fits(2000)
    too_large = qwen_like()
    too_large.max_tokens = 2048
    with pytest.raises(LLMError, match="output tokens per minute"):
        RequestPacer(too_large).require_fits(100)


def test_token_window():
    w = TokenWindow(7000)
    assert w.wait_ms(T0, 2000) == 0
    w.add(T0, 3000)
    w.add(T0 + 20, 3000)
    assert w.used_since(T0 + 30) == 6000
    assert 30000 <= w.wait_ms(T0 + 30, 2000) <= 31000
    assert w.wait_ms(T0 + 61, 2000) == 0
    assert not w.fits(7001)
    assert TokenWindow(0).wait_ms(T0, 1000000) == 0


def test_retry_policy():
    p = RetryPolicy(3, 1000, 30000)
    d = p.decide(0, 429, "7")
    assert d.retry and d.delay_ms == 7000
    d = p.decide(0, 429, "999")
    assert not d.retry and "stopping instead of waiting" in d.reason
    d = p.decide(0, 429, "5", "Rate limit reached on tokens per day (TPD): Limit 500000")
    assert not d.retry and "daily limit" in d.reason
    assert p.decide(0, 429, "5", "Rate limit reached on input tokens per minute (ITPM)").retry
    assert p.decide(0, 429, "").delay_ms == 1000
    assert p.decide(2, 503, "").delay_ms == 4000
    assert p.decide(1, 0, "").retry
    assert not p.decide(0, 400, "").retry and not p.decide(0, 401, "").retry
    d = p.decide(3, 429, "1")
    assert not d.retry and "gave up after 3 retries" in d.reason
    assert RetryPolicy.parse_retry_after("2.5") == 2500
    assert RetryPolicy.parse_retry_after("Wed, 21 Oct 2026 07:28:00 GMT") is None
    assert RetryPolicy.parse_retry_after("") is None


def test_request_too_large_is_not_retried_an_ordinary_rate_limit_is():
    p = RetryPolicy(4, 1000, 60000)
    too_large = '{"error":{"message":"Request too large for model `qwen/qwen3.8-27b` on output tokens per minute (OTPM): Limit 1000, Requested 2048.","type":"tokens","code":"rate_limit_exceeded"}}'
    d = p.decide(0, 429, "", too_large)
    assert not d.retry and "maxTokens" in d.reason
    reached = '{"error":{"message":"Rate limit reached ... on output tokens per minute (OTPM): Limit 1000, Used 843, Requested 920. Please try again in 45.78s."}}'
    d = p.decide(0, 429, "46", reached)
    assert d.retry and d.delay_ms == 46000


def test_groq_reset_durations():
    assert RetryPolicy.parse_duration("11.917s") == 11917
    assert RetryPolicy.parse_duration("1m26.4s") == 86400
    assert RetryPolicy.parse_duration("411.4ms") == 411
    assert RetryPolicy.parse_duration("2h3m") == 7380000
    assert RetryPolicy.parse_duration("soon") is None


def test_rate_limiter_keeps_the_minimum_gap():
    now = [0.0]
    slept = []
    limiter = RateLimiter(40, clock=lambda: now[0], sleep=lambda s: (slept.append(s), now.__setitem__(0, now[0] + s)))
    limiter.wait_turn()
    now[0] += 0.01
    limiter.wait_turn()
    assert slept == [pytest.approx(0.03)]
