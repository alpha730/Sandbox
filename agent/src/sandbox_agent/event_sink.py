class EventSink:
    """Where an LLM client publishes its events (LLMRequest, LLMResponse, RateLimitWait). The agent loop
    gives each run a sink that posts them to the gateway, which writes them to the run's log (design D3).
    The default sink drops them (unit tests that do not look at events)."""

    def publish(self, event_type: str, data: dict) -> None:
        pass


class RecordingSink(EventSink):
    """Keeps every event, in order (tests)."""

    def __init__(self):
        self.events = []

    def publish(self, event_type: str, data: dict) -> None:
        self.events.append((event_type, data))
