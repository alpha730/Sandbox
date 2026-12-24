from dataclasses import dataclass


@dataclass(frozen=True)
class PacerWait:
    """How long to wait before the next request, and why (0: no wait)."""
    delay_ms: int
    reason: str
