"""OpenAI-compatible chat-completions JSON, as C++ ChatFormat builds and parses it."""
from . import canonical_json
from .llm_error import LLMError
from .llm_response import LLMResponse
from .text_util import trim
from .token_usage import TokenUsage
from .tool_call import ToolCall

_OPEN = "<think>"
_CLOSE = "</think>"


class ChatFormat:

    @staticmethod
    def build_request(model: str, messages: list, tools: list, max_tokens=None, temperature: float = 0.0) -> dict:
        """The request body. `messages` are already in chat format (as the gateway returns them). Only our
        own function tools are allowed: anything else (provider built-in tools) is refused."""
        if not model:
            raise ValueError("model must be set (from the LLM config)")
        for tool in tools:
            if not isinstance(tool, dict) or tool.get("type") != "function" or "function" not in tool:
                raise ValueError("only function tools may be sent to the model, got: " + canonical_json.dumps(tool))
        body = {"model": model, "temperature": float(temperature), "messages": list(messages)}
        if tools:
            body["tools"] = list(tools)
            body["tool_choice"] = "auto"
        if max_tokens is not None:
            body["max_tokens"] = int(max_tokens)
        return body

    @staticmethod
    def split_reasoning(content: str):
        """Removes every <think>...</think> block (and an unclosed <think> to the end). Returns (the trimmed
        remaining content, the removed text joined by newlines)."""
        out, reasoning, pos = [], [], 0
        while True:
            start = content.find(_OPEN, pos)
            if start < 0:
                break
            out.append(content[pos:start])
            end = content.find(_CLOSE, start + len(_OPEN))
            inner_end = len(content) if end < 0 else end
            reasoning.append(trim(content[start + len(_OPEN):inner_end]))
            pos = len(content) if end < 0 else end + len(_CLOSE)
        out.append(content[min(pos, len(content)):])
        return trim("".join(out)), reasoning

    @staticmethod
    def parse_tool_call(call) -> ToolCall:
        if not isinstance(call, dict) or not isinstance(call.get("function"), dict):
            raise LLMError("malformed chat completion response: tool call without a function")
        function = call["function"]
        args = function.get("arguments")
        arguments = {}
        if isinstance(args, str):
            try:  # the model may emit invalid JSON; keep it so the tool can report the problem
                parsed = canonical_json.loads(args)
            except ValueError:
                parsed = None
            arguments = parsed if isinstance(parsed, dict) else {"__invalid_arguments__": args}
        elif isinstance(args, dict):
            arguments = args
        return ToolCall(_text(call, "id"), _text(function, "name"), arguments)

    @staticmethod
    def parse_response(body) -> LLMResponse:
        choices = body.get("choices") if isinstance(body, dict) else None
        if not isinstance(choices, list) or not choices or not isinstance(choices[0], dict) or "message" not in choices[0]:
            raise LLMError("malformed chat completion response: no choices[0].message")
        choice = choices[0]
        message = choice["message"]
        m = message if isinstance(message, dict) else {}
        reasoning = ""
        for key in ("reasoning", "reasoning_content"):
            if isinstance(m.get(key), str):
                reasoning = m[key]
        content = ""
        if isinstance(m.get("content"), str):
            content, parts = ChatFormat.split_reasoning(m["content"])
            for part in parts:
                reasoning = reasoning + "\n" + part if reasoning else part
        usage = TokenUsage()
        u = body.get("usage")
        if isinstance(u, dict):
            usage = TokenUsage(_count(u, "prompt_tokens"), _count(u, "completion_tokens"), _count(u, "total_tokens"))
        calls = [ChatFormat.parse_tool_call(c) for c in m["tool_calls"]] if isinstance(m.get("tool_calls"), list) else []
        return LLMResponse(content=content, reasoning=reasoning, usage=usage, tool_calls=calls,
                           finish_reason=_text(choice, "finish_reason"), model=_text(body, "model"), raw=body)

    @staticmethod
    def assistant_message(response: LLMResponse, call_ids=None) -> dict:
        """The assistant message C++ ChatFormat::messageJson builds for a reply (call ids as the model gave
        them, or the ones the engine assigned): arguments as canonical JSON, content null when there are
        tool calls and no text."""
        m = {"role": "assistant", "content": response.content}
        if response.tool_calls:
            ids = call_ids or [c.id for c in response.tool_calls]
            m["tool_calls"] = [{"id": i, "type": "function", "function": {"name": c.name, "arguments": canonical_json.dumps(c.arguments)}}
                               for i, c in zip(ids, response.tool_calls)]
            if not response.content:
                m["content"] = None
        return m


def _text(obj, key) -> str:
    """nlohmann value(key, ""): the string; "" if missing; another type is malformed."""
    v = obj.get(key) if isinstance(obj, dict) else None
    if v is None and (not isinstance(obj, dict) or key not in obj):
        return ""
    if not isinstance(v, str):
        raise LLMError(f"malformed chat completion response: {key} is not a string")
    return v


def _count(usage: dict, key: str) -> int:
    v = usage.get(key)
    return v if isinstance(v, int) and not isinstance(v, bool) else 0
