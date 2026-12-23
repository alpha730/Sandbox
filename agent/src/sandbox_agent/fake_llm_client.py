from .llm_client import LLMClient
from .llm_error import LLMError
from .llm_response import LLMResponse
from .model_format_error import ModelFormatError
from .tool_call import ToolCall


class FakeLLMClient(LLMClient):
    """Canned replies for tests; records every request. Never touches the network."""

    def __init__(self):
        super().__init__()
        self._replies = []
        self.requests = []
        self.tool_lists = []

    def enqueue(self, response: LLMResponse):
        self._replies.append(response)
        return self

    def enqueue_text(self, text: str):
        return self.enqueue(LLMResponse(content=text, finish_reason="stop", model="fake"))

    def enqueue_tool_call(self, tool: str, arguments: dict, call_id: str = ""):
        return self.enqueue(LLMResponse(tool_calls=[ToolCall(call_id, tool, arguments)], finish_reason="tool_calls", model="fake"))

    def enqueue_format_error(self, provider_message: str, failed_generation: str):
        self._replies.append(ModelFormatError(provider_message, failed_generation))
        return self

    def complete(self, messages, tools):
        self.requests.append(list(messages))
        self.tool_lists.append(list(tools))
        if not self._replies:
            raise LLMError("FakeLLMClient: no canned reply left")
        nxt = self._replies.pop(0)
        if isinstance(nxt, Exception):
            raise nxt
        return nxt

    def model_id(self):
        return "fake"

    def remaining(self) -> int:
        return len(self._replies)
