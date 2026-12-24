"""The provider's request count (x-ratelimit-limit-requests, x-ratelimit-remaining-requests,
x-ratelimit-reset-requests) and how long to wait until a number of requests is available.

Groq refills its per-day request limit continuously: x-ratelimit-reset-requests is the time until
the count is full again, so one request comes back every reset / (limit - remaining) (seen in the
Phase 6 logs: limit 100, one request every 864 s). With no limit header, a wait lasts until the
full reset. Not in C++ (design §13, Phase 6): the C++ version never ran into this limit.
Pure logic with explicit times (seconds on the caller's clock)."""
import math

from .llm_error import LLMError
from .pacer_wait import PacerWait

MARGIN_MS = 1000


class RequestAllowance:

    def __init__(self):
        self._limit = 0
        self._remaining = -1  # unknown until a reply (or the logs) says
        self._reset_ms = 0
        self._at = 0.0

    def known(self) -> bool:
        return self._remaining >= 0

    def record(self, at: float, limit: int, remaining: int, reset_ms: int) -> None:
        """What a reply's headers said at time `at` (a reply logged earlier: `at` in the past)."""
        if remaining < 0:
            return
        self._limit, self._remaining, self._reset_ms, self._at = max(0, limit), remaining, max(0, reset_ms), at

    def _interval_ms(self):
        if self._limit > self._remaining and self._reset_ms > 0:
            return self._reset_ms / (self._limit - self._remaining)
        return None

    def available(self, now: float) -> int:
        """Requests the server allows now, by its last count plus what has refilled since."""
        if not self.known():
            return -1
        elapsed_ms = max(0.0, (now - self._at) * 1000)
        interval = self._interval_ms()
        if interval is not None:
            return min(self._limit, self._remaining + int(elapsed_ms // interval))
        if self._limit > 0 and self._reset_ms > 0 and elapsed_ms >= self._reset_ms:
            return self._limit
        return self._remaining

    def wait(self, now: float, needed: int, what: str) -> PacerWait:
        """How long until `needed` requests are available (0 if they are, or nothing is known yet).
        Raises LLMError if `needed` is more than the limit itself: no wait would help."""
        if not self.known() or needed <= 0:
            return PacerWait(0, "")
        if self._limit > 0 and needed > self._limit:
            raise LLMError(f"{what} may need up to {needed} requests, more than the server's limit of {self._limit}")
        have = self.available(now)
        if have >= needed:
            return PacerWait(0, "")
        elapsed_ms = max(0.0, (now - self._at) * 1000)
        interval = self._interval_ms()
        if interval is not None:
            delay = math.ceil((needed - self._remaining) * interval - elapsed_ms)
        else:
            delay = math.ceil(self._reset_ms - elapsed_ms)
        limit = f" of {self._limit}" if self._limit > 0 else ""
        return PacerWait(max(0, delay) + MARGIN_MS, f"the server's request count: {what} needs {needed}, {have}{limit} left")
