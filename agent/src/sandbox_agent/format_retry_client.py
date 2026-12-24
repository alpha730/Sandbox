from .llm_client import LLMClient
from .model_format_error import ModelFormatError


class FormatRetryClient(LLMClient):
    """Decorator: when the provider rejects the model's output as malformed (ModelFormatError, Groq
    "tool_use_failed"), sends the same request again, up to `max_retries` times; if every attempt fails
    that way, raises the last ModelFormatError with the number of attempts. Other errors pass through.
    Each attempt is a normal request of the inner client, so it is logged and paced like any other."""

    def __init__(self, inner: LLMClient, max_retries: int):
        super().__init__()
        self._inner = inner
        self.max_retries = max(0, max_retries)
        self.retries_used = 0

    @property
    def events(self):
        return self._inner.events

    @events.setter
    def events(self, sink):
        if hasattr(self, "_inner"):
            self._inner.events = sink

    def complete(self, messages, tools):
        attempt = 1
        while True:
            try:
                return self._inner.complete(messages, tools)
            except ModelFormatError as e:
                if attempt > self.max_retries:
                    raise e.with_attempts(attempt) from None
                self.retries_used += 1
                attempt += 1

    def model_id(self):
        return self._inner.model_id()

    def begin_run(self, start_response):
        self._inner.begin_run(start_response)

    def observe(self, result):
        self._inner.observe(result)

    def wait_before_run(self, planning_calls):
        return self._inner.wait_before_run(planning_calls)

    def note_waited(self, wait):
        self._inner.note_waited(wait)

    def seed_rate_limits(self, seen):
        self._inner.seed_rate_limits(seen)
