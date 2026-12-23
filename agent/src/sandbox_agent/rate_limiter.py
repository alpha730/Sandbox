import time


class RateLimiter:
    """A minimum gap between consecutive requests (port of C++ RateLimiter). Clock and sleep are injectable."""

    def __init__(self, min_delay_ms: int, clock=time.monotonic, sleep=time.sleep):
        self._min = min_delay_ms / 1000.0
        self._clock = clock
        self._sleep = sleep
        self._last = None

    def wait_turn(self) -> float:
        """Sleeps until at least the gap has passed since the previous call; returns the seconds waited."""
        start = self._clock()
        if self._last is not None and start < self._last + self._min:
            self._sleep(self._last + self._min - start)
        self._last = self._clock()
        return self._last - start
