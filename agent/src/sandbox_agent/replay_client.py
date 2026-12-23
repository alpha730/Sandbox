"""Serves recorded model replies instead of calling Groq (design D6), and publishes the same events as
the C++ ReplayClient: an LLMRequest with the request it would have sent (model "replay:<file>", no
max_tokens) and an LLMResponse with the recorded body. No network."""
import json
from pathlib import Path

from .chat_format import ChatFormat
from .llm_client import LLMClient
from .llm_error import LLMError


def replies_from_log(path, run_id: str = "") -> list:
    """The status-200 LLMResponse bodies of `run_id` (every run if "") in a C++ or gateway audit log."""
    bodies = []
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        try:
            event = json.loads(line)
        except ValueError:
            continue
        if not isinstance(event, dict) or event.get("type") != "LLMResponse":
            continue
        if run_id and event.get("run_id") != run_id:
            continue
        data = event.get("data", {})
        if data.get("status") == 200 and "body" in data:
            bodies.append(data["body"])
    return bodies


class ReplayClient(LLMClient):

    def __init__(self, bodies=None, model: str = "replay", root="."):
        super().__init__()
        self._bodies = list(bodies or [])
        self._model = model
        self._next = 0
        self._root = Path(root)

    @staticmethod
    def from_audit_log(path, run_id: str = "") -> "ReplayClient":
        bodies = replies_from_log(path, run_id)
        if not bodies:
            raise LLMError(f"no recorded model replies in {Path(path).as_posix()}")
        return ReplayClient(bodies, "replay:" + Path(path).name)

    def begin_run(self, start_response: dict) -> None:
        """Takes the recording the gateway chose ("replay": log, run_id, model) when none was given."""
        replay = start_response.get("replay")
        if replay and not self._bodies:
            self._bodies = replies_from_log(self._root / replay["log"], replay.get("run_id", ""))
            self._model = replay["model"]
            self._next = 0

    def model_id(self):
        return self._model

    def complete(self, messages, tools):
        self.events.publish("LLMRequest", {"provider": "replay", "model": self._model, "attempt": 1,
                                           "body": ChatFormat.build_request(self._model, messages, tools)})
        if self._next >= len(self._bodies):
            raise LLMError(f"ReplayClient: the run asked for more replies than were recorded ({len(self._bodies)}); "
                           "the replayed run has diverged")
        body = self._bodies[self._next]
        self._next += 1
        self.events.publish("LLMResponse", {"provider": "replay", "requested_model": self._model, "model": self._model,
                                            "status": 200, "body": body})
        return ChatFormat.parse_response(body)
