"""Whether a failed HTTP attempt is retried, and after how long (port of C++ RetryPolicy).
- 429: Retry-After seconds if present, else exponential backoff. A Retry-After longer than the
  maximum delay, a 429 that names a daily limit, or a 429 "Request too large" is never retried.
- 5xx and transport failures (status 0): exponential backoff. Anything else: no retry.
Delays never exceed the maximum; no retry once max_retries retries have been used."""
import re
from dataclasses import dataclass

from .text_util import contains_any, trim


@dataclass(frozen=True)
class RetryDecision:
    retry: bool
    delay_ms: int
    reason: str


# A decimal number as C strtod reads one here (sign, digits, point, exponent); no "inf", "nan", "1_000".
_NUMBER = re.compile(r"[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?")


def _strtod_prefix(s: str, i: int):
    """The decimal number at s[i:], as (value, end), or None."""
    m = _NUMBER.match(s, i)
    return (float(m.group(0)), m.end()) if m else None


class RetryPolicy:

    def __init__(self, max_retries: int, base_delay_ms: int, max_delay_ms: int):
        self.max_retries = max_retries
        self._base = base_delay_ms
        self._max = max_delay_ms

    @staticmethod
    def parse_retry_after(header: str):
        value = trim(header or "")
        m = _NUMBER.fullmatch(value)
        if not m or float(value) < 0:
            return None
        return int(float(value) * 1000.0 + 0.5)

    @staticmethod
    def parse_duration(raw: str):
        """Groq's x-ratelimit-reset-* durations: "1m26.4s", "11.917s", "411.4ms", "2h3m" -> ms."""
        s = trim(raw or "")
        if not s:
            return None
        total = 0.0
        i = 0
        while i < len(s):
            parsed = _strtod_prefix(s, i)
            if parsed is None or parsed[0] < 0:
                return None
            value, i = parsed
            if s.startswith("ms", i):
                total += value
                i += 2
            elif i < len(s) and s[i] == "h":
                total += value * 3600000
                i += 1
            elif i < len(s) and s[i] == "m":
                total += value * 60000
                i += 1
            elif i < len(s) and s[i] == "s":
                total += value * 1000
                i += 1
            else:
                return None
        return int(total + 0.5)

    @staticmethod
    def mentions_daily_limit(body: str) -> bool:
        return contains_any(body, ["per day", "(TPD)", "(RPD)", "daily"])

    @staticmethod
    def says_request_too_large(body: str) -> bool:
        return "Request too large" in body

    def _backoff(self, retries_so_far: int) -> int:
        return min(self._base * (1 << min(retries_so_far, 20)), self._max)

    def decide(self, retries_so_far: int, status: int, retry_after: str = "", body: str = "") -> RetryDecision:
        retryable = status == 429 or status == 0 or status >= 500
        if not retryable:
            return RetryDecision(False, 0, f"HTTP {status} is not retryable")
        if status == 429 and self.mentions_daily_limit(body):
            return RetryDecision(False, 0, "429 names a daily limit; stopping instead of waiting")
        if status == 429 and self.says_request_too_large(body):
            return RetryDecision(False, 0, "429: the request alone exceeds a per-minute limit (check maxTokens); retrying cannot help")
        if retries_so_far >= self.max_retries:
            return RetryDecision(False, 0, f"gave up after {self.max_retries} retries")
        if status == 429:
            after = self.parse_retry_after(retry_after)
            if after is not None:
                if after > self._max:
                    return RetryDecision(False, 0, f"429 asks to wait {after // 1000} s, more than maxBackoffMs; stopping instead of waiting")
                return RetryDecision(True, after, "429: waiting Retry-After")
            return RetryDecision(True, self._backoff(retries_so_far), "429 without Retry-After: backoff")
        return RetryDecision(True, self._backoff(retries_so_far), "transport error: backoff" if status == 0 else "server error: backoff")
