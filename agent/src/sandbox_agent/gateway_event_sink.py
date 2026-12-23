from .event_sink import EventSink


class GatewayEventSink(EventSink):
    """Posts a run's LLM events to the gateway at the moment they happen, so the log keeps the C++ order
    (LLMRequest before the call, LLMResponse after it). The gateway refuses a request that breaks strict
    parity (409 parity_violation) before the client sends it to the model."""

    def __init__(self, gateway, run_id: str, inner: EventSink = None):
        self._gateway = gateway
        self._run_id = run_id
        self._inner = inner

    def publish(self, event_type, data):
        if self._inner is not None:
            self._inner.publish(event_type, data)
        self._gateway.post_event(self._run_id, event_type, data)
