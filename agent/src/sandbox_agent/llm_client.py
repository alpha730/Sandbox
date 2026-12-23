from .event_sink import EventSink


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
