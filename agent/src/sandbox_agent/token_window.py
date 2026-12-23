class TokenWindow:
    """Sliding one-minute window of tokens spent (port of C++ TokenWindow). Times are seconds on a
    monotonic clock, passed in explicitly, so the rules are tested without sleeping."""

    def __init__(self, limit_per_minute: int):
        self.limit = limit_per_minute
        self._spent = []

    def add(self, at: float, tokens: int) -> None:
        if tokens > 0:
            self._spent.append((at, tokens))

    def used_since(self, now: float) -> int:
        return sum(t for at, t in self._spent if now - at < 60.0)

    def fits(self, tokens: int) -> bool:
        return self.limit <= 0 or tokens <= self.limit

    def wait_ms(self, now: float, tokens: int) -> int:
        """How long until `tokens` more fit under the limit; 0 if they fit or the limit is unknown."""
        if self.limit <= 0:
            return 0
        used = self.used_since(now)
        if used + tokens <= self.limit:
            return 0
        for at, spent in self._spent:
            if now - at >= 60.0:
                continue
            used -= spent
            if used + tokens <= self.limit:
                return int((at + 60.0 - now) * 1000) + 250  # small safety margin
        return 60000
