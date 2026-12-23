"""GroqClient and FormatRetryClient against a mock HTTP transport (no network): the exact body bytes,
the events (as C++ GroqClient publishes them), 429 Retry-After, daily limits, tool_use_failed and its
resends, transport errors, the model check, and the key never leaving the client."""
import json

import httpx
import pytest

from sandbox_agent import canonical_json
from sandbox_agent.config_error import ConfigError
from sandbox_agent.event_sink import RecordingSink
from sandbox_agent.format_retry_client import FormatRetryClient
from sandbox_agent.groq_client import GroqClient
from sandbox_agent.llm_config import LLMConfig
from sandbox_agent.llm_error import LLMError
from sandbox_agent.model_format_error import ModelFormatError

KEY = "gsk_TEST" + "k3y" * 12
MESSAGES = [{"role": "system", "content": "sys"}, {"role": "user", "content": "Summarise my unread emails."}]
TOOLS = [{"type": "function", "function": {"name": "list_unread_emails", "description": "d", "parameters": {"type": "object"}}}]


def reply_body(text="Done.", usage=(1200, 50, 1250)):
    return {"id": "chatcmpl-1", "model": "qwen/qwen3.8-27b", "choices": [{"index": 0, "finish_reason": "stop",
            "message": {"role": "assistant", "content": text}}],
            "usage": {"prompt_tokens": usage[0], "completion_tokens": usage[1], "total_tokens": usage[2], "queue_time": 0.194833249}}


class Server:
    """A scripted Groq: each request gets the next canned (status, body, headers)."""

    def __init__(self, *replies):
        self.replies = list(replies)
        self.requests = []

    def __call__(self, request: httpx.Request):
        self.requests.append(request)
        if request.url.path.endswith("/models"):
            return httpx.Response(200, json={"data": [{"id": "openai/gpt-oss-20b"}, {"id": "qwen/qwen3.8-27b"}]})
        status, body, headers = self.replies.pop(0)
        if isinstance(body, Exception):
            raise body
        return httpx.Response(status, content=body if isinstance(body, str) else json.dumps(body), headers=headers)


def make(server, **overrides):
    config = LLMConfig.load_file(__import__("support").ROOT / "shared" / "configs" / "llm" / "groq_qwen3.json")
    for k, v in overrides.items():
        setattr(config, k, v)
    now = [1000.0]
    slept = []

    def sleep(s):
        slept.append(s)
        now[0] += s

    client = GroqClient(config, http=httpx.Client(transport=httpx.MockTransport(server)), clock=lambda: now[0], sleep=sleep,
                        environ={"GROQ_API_KEY_SANDBOX": "  " + KEY + "\n"})
    sink = RecordingSink()
    client.events = sink
    return client, sink, slept


def no_key_anywhere(*things):
    for t in things:
        assert KEY not in (t if isinstance(t, str) else canonical_json.dumps(t))


def test_a_reply_sends_the_canonical_body_and_publishes_the_cpp_events():
    server = Server((200, reply_body(), {"x-request-id": "req_1", "x-ratelimit-remaining-tokens": "6000", "set-cookie": "a=b"}))
    client, sink, _ = make(server)
    r = client.complete(MESSAGES, TOOLS)
    assert r.content == "Done." and r.usage.total_tokens == 1250
    sent = server.requests[0]
    expected = {"max_tokens": 800, "messages": MESSAGES, "model": "qwen/qwen3.8-27b", "temperature": 0.0, "tool_choice": "auto", "tools": TOOLS}
    assert sent.content == canonical_json.dump_bytes(expected)
    assert sent.headers["authorization"] == "Bearer " + KEY and "origin" not in sent.headers
    (t1, req), (t2, resp) = sink.events
    assert (t1, t2) == ("LLMRequest", "LLMResponse")
    assert req == {"provider": "groq", "model": "qwen/qwen3.8-27b", "url": "https://api.groq.com/openai/v1/chat/completions",
                   "attempt": 1, "body": expected}
    assert resp["headers"] == {"x-request-id": "req_1", "x-ratelimit-remaining-tokens": "6000"}  # no cookies
    assert resp["status"] == 200 and resp["model"] == "qwen/qwen3.8-27b" and resp["requested_model"] == "qwen/qwen3.8-27b"
    assert resp["usage"] == {"prompt_tokens": 1200, "completion_tokens": 50, "total_tokens": 1250} and resp["reasoning"] == ""
    assert canonical_json.dumps(resp["body"]["usage"]).endswith('"queue_time":0.19483324899999999,"total_tokens":1250}')
    no_key_anywhere(sink.events, repr(client), str(client))


def test_a_429_waits_retry_after_then_retries():
    server = Server((429, {"error": {"message": "Rate limit reached on tokens per minute (TPM)"}}, {"retry-after": "7"}),
                    (200, reply_body(), {}))
    client, sink, slept = make(server)
    assert client.complete(MESSAGES, TOOLS).content == "Done."
    types = [t for t, _ in sink.events]
    assert types == ["LLMRequest", "LLMResponse", "RateLimitWait", "LLMRequest", "LLMResponse"]
    assert sink.events[2][1] == {"wait_ms": 7000, "reason": "429: waiting Retry-After"}
    assert sink.events[3][1]["attempt"] == 2 and sink.events[1][1]["headers"] == {"retry-after": "7"}
    assert 7.0 in slept


def test_a_daily_limit_is_never_retried():
    server = Server((429, {"error": {"message": "Rate limit reached on tokens per day (TPD): Limit 200000"}}, {"retry-after": "5"}))
    client, sink, _ = make(server)
    with pytest.raises(LLMError, match="daily limit") as e:
        client.complete(MESSAGES, TOOLS)
    assert len(server.requests) == 1
    no_key_anywhere(str(e.value))


def test_tool_use_failed_is_a_model_format_error_and_the_decorator_resends():
    failed = {"error": {"message": "tool call validation failed", "type": "invalid_request_error", "code": "tool_use_failed",
                        "failed_generation": "<tool_call>broken</tool_call>"}}
    server = Server((400, failed, {}), (400, failed, {}), (400, failed, {}))
    client, sink, _ = make(server)
    retrying = FormatRetryClient(client, 2)
    with pytest.raises(ModelFormatError) as e:
        retrying.complete(MESSAGES, TOOLS)
    assert e.value.attempts == 3 and e.value.failed_generation == "<tool_call>broken</tool_call>"
    assert e.value.abort_detail() == {"attempts": 3, "provider_message": "tool call validation failed",
                                      "failed_generation": "<tool_call>broken</tool_call>"}
    assert [d["attempt"] for t, d in sink.events if t == "LLMRequest"] == [1, 1, 1]  # each resend is a fresh request
    server2 = Server((400, failed, {}), (200, reply_body("Fixed."), {}))
    client2, _, _ = make(server2)
    again = FormatRetryClient(client2, 2)
    assert again.complete(MESSAGES, TOOLS).content == "Fixed." and again.retries_used == 1


def test_transport_errors_back_off_and_other_4xx_stop():
    server = Server((0, httpx.ConnectError("connection refused"), {}), (200, reply_body(), {}))
    client, sink, slept = make(server)
    assert client.complete(MESSAGES, TOOLS).content == "Done."
    first = sink.events[1][1]
    assert first["status"] == 0 and "ConnectError" in first["transport_error"] and 1.0 in slept
    server = Server((401, {"error": {"message": "Invalid API Key " + KEY}}, {}))
    client, sink, _ = make(server)
    with pytest.raises(LLMError) as e:
        client.complete(MESSAGES, TOOLS)
    assert "[REDACTED]" in str(e.value)
    no_key_anywhere(str(e.value), sink.events)


def test_the_model_check_and_a_missing_key():
    client, _, _ = make(Server())
    check = client.require_model_available()
    assert check["found"] and check["available_models"] == ["openai/gpt-oss-20b", "qwen/qwen3.8-27b"]
    assert client.model_id() == "qwen/qwen3.8-27b"
    missing, _, _ = make(Server(), model="llama-x")
    with pytest.raises(ConfigError, match="not in this account's model list"):
        missing.require_model_available()
    config = LLMConfig()
    with pytest.raises(ConfigError) as e:
        GroqClient(config, environ={})
    assert "GROQ_API_KEY_SANDBOX is not set or is empty" in str(e.value)
    with pytest.raises(ConfigError, match="marked unavailable"):
        GroqClient(LLMConfig(available=False), environ={"GROQ_API_KEY_SANDBOX": KEY})


def test_output_token_pacing_waits_before_a_request_that_would_pass_the_limit():
    server = Server((200, reply_body(usage=(1200, 600, 1800)), {}), (200, reply_body(), {}))
    client, sink, slept = make(server, min_delay_ms=0, requests_per_minute=0)
    client.complete(MESSAGES, TOOLS)  # 600 output tokens now in the window; 600 + 800 reserved > 1000
    client.complete(MESSAGES, TOOLS)
    waits = [d for t, d in sink.events if t == "RateLimitWait"]
    assert waits and waits[0]["reason"] == "output-token pacing" and 59000 <= waits[0]["wait_ms"] <= 60250
