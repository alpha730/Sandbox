from .chat_format import ChatFormat
from .event_sink import EventSink
from .llm_error import LLMError
from .token_usage import TokenUsage


class UsageTracker(EventSink):
    """Adds up the successful model calls of a run (requests, token usage, reasoning) from the LLMResponse
    events, for the CLI summary (C++ LLMUsageTracker). Never an input to a check. Wraps another sink."""

    def __init__(self, inner: EventSink = None):
        self._inner = inner or EventSink()
        self.requests = 0
        self.usage = TokenUsage()
        self.reasoning = []

    def publish(self, event_type, data):
        self._inner.publish(event_type, data)
        if event_type != "LLMResponse" or data.get("status") != 200 or not isinstance(data.get("body"), dict):
            return
        try:
            r = ChatFormat.parse_response(data["body"])
        except LLMError:
            return
        self.requests += 1
        self.usage = self.usage + r.usage
        if r.reasoning:
            self.reasoning.append(r.reasoning)
