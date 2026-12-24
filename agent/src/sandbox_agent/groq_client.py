"""Calls Groq's OpenAI-compatible chat-completions endpoint (port of C++ GroqClient). The only code in
the project that reads the API key or talks to api.groq.com.

- The key comes only from the environment variable named by the LLM config's apiKeyEnv (default
  GROQ_API_KEY_SANDBOX). It is held in one private attribute, used only for the Authorization header,
  and never logged, printed, put in an error message or sent to the gateway: every event goes through
  _without_key(), and repr() does not show it.
- Model, URL, delays and retry limits come from the LLMConfig; temperature is always 0; max_tokens as
  configured. The body sent is the canonical JSON of the request (byte-identical to C++ body.dump()).
- Every HTTP attempt is published as an LLMRequest / LLMResponse pair, exactly as C++ publishes them,
  and every wait as a RateLimitWait.
- Requests are paced (RequestPacer, RateLimiter), including by the server's request count
  (x-ratelimit-*-requests): before a run (wait_before_run, the run's worst case) and before every
  request, so the per-day request limit is waited for instead of answered with a 429; a 429 is handled by RetryPolicy (Retry-After,
  backoff, never retried when it names a daily limit or the request is too large); an HTTP 400
  tool_use_failed raises ModelFormatError (FormatRetryClient decides whether to resend)."""
import logging
import os
import time

import httpx

from . import canonical_json
from .chat_format import ChatFormat
from .config_error import ConfigError
from .llm_client import LLMClient
from .llm_config import LLMConfig
from .llm_error import LLMError
from .model_format_error import ModelFormatError
from .model_list import ModelList
from .rate_limiter import RateLimiter
from .request_pacer import RequestPacer
from .retry_policy import RetryPolicy
from .text_util import to_lower, trim

# httpx and httpcore log request lines (never headers) at INFO/DEBUG; keep them quiet regardless.
for _name in ("httpx", "httpcore"):
    logging.getLogger(_name).setLevel(logging.WARNING)

_REDACTED = "[REDACTED]"


class GroqClient(LLMClient):

    def __init__(self, config: LLMConfig, http: httpx.Client = None, clock=time.monotonic, sleep=time.sleep, environ=None):
        super().__init__()
        config.require_available()
        self._config = config
        self.__key = self._read_key(config.api_key_env, os.environ if environ is None else environ)
        self._http = http or httpx.Client(timeout=config.timeout_ms / 1000.0)
        self._clock = clock
        self._sleep = sleep
        self._retry = RetryPolicy(config.max_retries, config.backoff_base_ms, config.max_backoff_ms)
        self._limiter = RateLimiter(config.effective_min_delay_ms(), clock, sleep)
        self._pacer = RequestPacer(config)
        self._chars_per_token = 3.0
        self._waited = []  # waits before the next run, logged when it begins

    def __repr__(self):
        return f"GroqClient(model={self._config.model!r}, key from ${self._config.api_key_env})"

    __str__ = __repr__

    @staticmethod
    def _read_key(variable: str, environ) -> str:
        value = trim(environ.get(variable, "") or "")
        if not value:
            raise ConfigError("LLM config", "apiKeyEnv", f"environment variable {variable} is not set or is empty; set it to your Groq API key")
        return value

    def model_id(self):
        return self._config.model

    def _auth(self) -> dict:
        return {"Authorization": "Bearer " + self.__key}

    # ---------------------------------------------------------------- model check

    def require_model_available(self) -> dict:
        """GETs the account's model list; raises ConfigError if the configured model is missing (LLMError if
        the list cannot be fetched). Returns the ModelCheck data (key-free) for the caller to report."""
        ids, problem, status = [], "", 0
        try:
            r = self._http.get(self._config.models_url, headers=self._auth())
            status = r.status_code
            try:
                parsed = canonical_json.loads(r.text) if status == 200 else None
            except ValueError:
                parsed = None
            if status != 200 or parsed is None:
                problem = f"HTTP {status}: " + self._without_key(r.text[:300])
            else:
                ids = ModelList.parse_ids(parsed)
        except httpx.HTTPError as e:
            problem = self._without_key(type(e).__name__ + ": " + str(e))
        check = self._without_key_json({"url": self._config.models_url, "model": self._config.model, "status": status,
                                        "found": self._config.model in ids, "available_models": ids, "problem": problem})
        if problem:
            raise LLMError(f"could not fetch the model list from {self._config.models_url}: {problem}")
        ModelList.require_listed(self._config.model, ids)
        return check

    # ---------------------------------------------------------------- the server's request count

    def seed_rate_limits(self, seen: dict) -> None:
        if seen and seen.get("found"):
            age_s = max(0, int(seen.get("age_ms", 0))) / 1000.0
            self._record_request_count(self._clock() - age_s, seen.get("headers") or {})

    def wait_before_run(self, planning_calls: int):
        needed = planning_calls + self._config.format_retries  # the budget guard's worst case (RunBudget)
        return self._pacer.requests.wait(self._clock(), needed, "this run")

    def note_waited(self, wait) -> None:
        if wait.delay_ms > 0:
            self._waited.append(wait)

    def begin_run(self, start_response: dict) -> None:
        for wait in self._waited:
            self._publish_wait(wait.delay_ms, "before the run started: " + wait.reason)
        self._waited = []

    def _record_request_count(self, at: float, headers: dict) -> None:
        if "x-ratelimit-remaining-requests" not in headers:
            return
        reset = RetryPolicy.parse_duration(headers.get("x-ratelimit-reset-requests", "")) or 0
        self._pacer.requests.record(at, _atoll(headers.get("x-ratelimit-limit-requests", "0")),
                                    _atoll(headers["x-ratelimit-remaining-requests"]), int(reset))

    # ---------------------------------------------------------------- request loop

    def complete(self, messages, tools):
        body = ChatFormat.build_request(self._config.model, messages, tools, self._config.max_tokens)
        body_bytes = canonical_json.dump_bytes(body)
        input_tokens = int(len(body_bytes) / self._chars_per_token) + 1
        self._pacer.require_fits(input_tokens)
        retries = 0
        while True:
            self._pace_for(input_tokens)
            self._limiter.wait_turn()
            self.events.publish("LLMRequest", self._without_key_json(
                {"provider": "groq", "model": self._config.model, "url": self._config.base_url, "attempt": retries + 1, "body": body}))
            reply = self._post(body_bytes)
            self._publish_response(retries, reply)
            self._record_usage(reply, len(body_bytes))
            if reply["status"] == 200:
                return self._parse_success(reply)
            if reply["status"] == 400:
                parsed = self._parse_or_none(reply["body"])
                error = ModelFormatError.from_error_body(self._without_key_json(parsed) if parsed is not None else None)
                if error is not None:
                    raise error
            decision = self._retry.decide(retries, reply["status"], reply["retry_after"], reply["body"])
            if not decision.retry:
                detail = reply["transport_error"] if reply["status"] == 0 else reply["body"][:600]
                raise LLMError(f"Groq request failed (HTTP {reply['status']}; {decision.reason}): {self._without_key(detail)}")
            self._publish_wait(decision.delay_ms, decision.reason)
            self._sleep(decision.delay_ms / 1000.0)
            retries += 1

    def _post(self, body_bytes: bytes) -> dict:
        reply = {"status": 0, "body": "", "retry_after": "", "headers": {}, "transport_error": "", "latency_ms": 0}
        start = time.perf_counter()
        try:
            r = self._http.post(self._config.base_url, content=body_bytes,
                                headers={**self._auth(), "Content-Type": "application/json"})
        except httpx.HTTPError as e:
            reply["latency_ms"] = int((time.perf_counter() - start) * 1000)
            reply["transport_error"] = type(e).__name__ + ": " + str(e)
            return reply
        reply["latency_ms"] = int((time.perf_counter() - start) * 1000)
        reply["status"] = r.status_code
        reply["body"] = r.text
        for name, value in r.headers.items():
            lower = to_lower(name)
            if lower == "retry-after":
                reply["retry_after"] = value
            if lower == "retry-after" or lower == "x-request-id" or lower.startswith("x-ratelimit-"):
                reply["headers"][lower] = value
        return reply

    @staticmethod
    def _parse_or_none(text: str):
        try:
            return canonical_json.loads(text)
        except ValueError:
            return None

    def _pace_for(self, input_tokens: int) -> None:
        wait = self._pacer.next_wait(self._clock(), input_tokens)
        if wait.delay_ms <= 0:
            return
        self._publish_wait(wait.delay_ms, wait.reason)
        self._sleep(wait.delay_ms / 1000.0)

    def _publish_wait(self, delay_ms: int, reason: str) -> None:
        self.events.publish("RateLimitWait", {"wait_ms": delay_ms, "reason": reason})

    def _record_usage(self, reply: dict, body_len: int) -> None:
        now = self._clock()
        headers = reply["headers"]
        if "x-ratelimit-remaining-tokens" in headers:
            reset = RetryPolicy.parse_duration(headers["x-ratelimit-reset-tokens"]) if "x-ratelimit-reset-tokens" in headers else None
            self._pacer.record_server_tokens(now, _atoll(headers["x-ratelimit-remaining-tokens"]), reset or 0)
        self._record_request_count(now, headers)
        if reply["status"] != 200:
            return
        parsed = self._parse_or_none(reply["body"])
        if not isinstance(parsed, dict) or not isinstance(parsed.get("usage"), dict):
            return
        u = parsed["usage"]
        prompt = u.get("prompt_tokens", 0) or 0
        self._pacer.record_reply(now, prompt, u.get("total_tokens", 0) or 0, u.get("completion_tokens", 0) or 0)
        if prompt > 0:  # keep the estimate slightly high: 90% of the observed bytes per token
            self._chars_per_token = 0.9 * body_len / prompt

    def _parse_success(self, reply: dict):
        parsed = self._parse_or_none(reply["body"])
        if parsed is None:
            raise LLMError("Groq returned HTTP 200 with a body that is not JSON")
        response = ChatFormat.parse_response(parsed)
        response.latency_ms = reply["latency_ms"]
        return response

    def _publish_response(self, retries: int, reply: dict) -> None:
        parsed = self._parse_or_none(reply["body"])
        payload = {"provider": "groq", "requested_model": self._config.model, "attempt": retries + 1, "status": reply["status"],
                   "latency_ms": reply["latency_ms"], "headers": reply["headers"], "body": reply["body"] if parsed is None else parsed}
        if isinstance(parsed, dict) and "model" in parsed:
            payload["model"] = parsed["model"]
        if reply["status"] == 200 and parsed is not None:
            try:  # convenience copies for reading the log; the full body is authoritative
                r = ChatFormat.parse_response(parsed)
                payload["reasoning"] = r.reasoning
                payload["usage"] = {"prompt_tokens": r.usage.prompt_tokens, "completion_tokens": r.usage.completion_tokens,
                                    "total_tokens": r.usage.total_tokens}
            except LLMError:
                pass
        if reply["transport_error"]:
            payload["transport_error"] = reply["transport_error"]
        self.events.publish("LLMResponse", self._without_key_json(payload))

    # ---------------------------------------------------------------- the key never leaves

    def _without_key(self, text: str) -> str:
        return text.replace(self.__key, _REDACTED)

    def _without_key_json(self, value):
        dumped = canonical_json.dumps(value)
        if self.__key not in dumped:
            return value
        return canonical_json.loads(dumped.replace(self.__key, _REDACTED))


def _atoll(text: str) -> int:
    """C atoll: leading white space, an optional sign and digits; 0 if none."""
    s = text.lstrip(" \t\n\v\f\r")
    sign, i = 1, 0
    if s[:1] in ("+", "-"):
        sign, i = (-1 if s[0] == "-" else 1), 1
    j = i
    while j < len(s) and "0" <= s[j] <= "9":
        j += 1
    return sign * int(s[i:j]) if j > i else 0
