from .event_sink import EventSink
from .pacer_wait import PacerWait


class LLMClient:
    """Answers one planning request (Strategy): complete(messages, tools) -> LLMResponse. `messages` and
    `tools` are in chat format, exactly as they go into the request body. Raises LLMError (or
    ModelFormatError) when no usable reply can be had."""

    def __init__(self):
        self.events = EventSink()

    def complete(self, messages: list, tools: list):
        raise NotImplementedError

    def model_id(self) -> str:
        raise NotImplementedError

    def begin_run(self, start_response: dict) -> None:
        """Called once with the gateway's start response (a replay client picks its recording here)."""

    def observe(self, result: dict) -> None:
        """Called with every tool result the gateway reports, in order (a scripted client needs them)."""

    def wait_before_run(self, planning_calls: int) -> PacerWait:
        """How long to wait before starting a run that may make `planning_calls` planning calls, so the
        provider's request limit covers it (0: start now). Only a client that calls a provider waits."""
        return PacerWait(0, "")

    def note_waited(self, wait: PacerWait) -> None:
        """The caller waited `wait` before starting the next run; logged when that run begins."""

    def seed_rate_limits(self, seen: dict) -> None:
        """The provider's rate-limit headers as last logged (the gateway's GET /rate-limits)."""
