"""ChatFormat (ports of the C++ test_llm cases) and request parity P1 / P2 (design §7) against the C++
live requests: the fixture logs, the 11 Phase B recordings, and SANDBOX_CPP_LOGS when set."""
from pathlib import Path

import pytest

from sandbox_agent import canonical_json
from sandbox_agent.chat_format import ChatFormat
from sandbox_agent.llm_error import LLMError
from support import FIXTURES, cpp_log_folders, events, golden


def _live_logs():
    files = sorted(FIXTURES.glob("*.jsonl")) + sorted((golden() / "replay" / "recordings").rglob("*.jsonl"))
    for folder in cpp_log_folders():
        files += sorted(Path(folder).rglob("*.jsonl"))
    return files


def _requests_and_replies(path):
    """(request body, the reply body that followed it, or None) for each attempt with status 200."""
    out, pending = [], None
    for e in events(path):
        if e["type"] == "LLMRequest":
            pending = e["data"]["body"]
        elif e["type"] == "LLMResponse" and pending is not None:
            out.append((pending, e["data"]["body"] if e["data"].get("status") == 200 else None))
            pending = None
    return out


def test_p1_every_logged_cpp_request_is_rebuilt_byte_for_byte():
    checked = 0
    for log in _live_logs():
        for body, _ in _requests_and_replies(log):
            rebuilt = ChatFormat.build_request(body["model"], body["messages"], body.get("tools", []), body.get("max_tokens"))
            assert canonical_json.dumps(rebuilt) == canonical_json.dumps(body), f"{log.name}: request differs"
            checked += 1
    assert checked >= 100


def test_p2_the_next_request_holds_the_assistant_message_built_from_the_reply():
    """messages(k+1) = messages(k) + the assistant message built from reply k + the tool / user messages."""
    checked = 0
    for log in _live_logs():
        pairs = _requests_and_replies(log)
        for (body, reply), (nxt, _) in zip(pairs, pairs[1:]):
            if reply is None or nxt["messages"][:len(body["messages"])] != body["messages"]:
                continue  # a resend after an error, or a new run in the same log
            built = ChatFormat.assistant_message(ChatFormat.parse_response(reply))
            assert canonical_json.dumps(nxt["messages"][len(body["messages"])]) == canonical_json.dumps(built), log.name
            checked += 1
    assert checked >= 70  # 72 pairs in the fixtures and recordings (more with SANDBOX_CPP_LOGS)


def test_request_uses_the_model_temperature_zero_and_function_tools_only():
    call = {"id": "c1", "type": "function", "function": {"name": "read_file", "arguments": '{"path":"/a"}'}}
    messages = [{"role": "system", "content": "sys"}, {"role": "user", "content": "task"},
                {"role": "assistant", "content": None, "tool_calls": [call]},
                {"role": "tool", "content": "file text", "tool_call_id": "c1"}]
    tools = [{"type": "function", "function": {"name": "read_file", "description": "d", "parameters": {}}}]
    body = ChatFormat.build_request("llama-3.1-8b-instant", messages, tools)
    assert body["temperature"] == 0.0 and isinstance(body["temperature"], float)
    assert body["tool_choice"] == "auto" and "max_tokens" not in body
    assert canonical_json.dumps(body).startswith('{"messages":')
    for bad in ({"type": "browser_search"}, {"type": "code_interpreter"}):
        with pytest.raises(ValueError):
            ChatFormat.build_request("m", messages, [bad])
    with pytest.raises(ValueError):
        ChatFormat.build_request("", messages, tools)
    no_tools = ChatFormat.build_request("m", messages, [], 256)
    assert "tools" not in no_tools and no_tools["max_tokens"] == 256


def test_parses_text_tool_calls_and_bad_tool_arguments():
    body = {"model": "llama-3.1-8b-instant", "choices": [{"finish_reason": "tool_calls", "message": {"role": "assistant", "content": None,
            "tool_calls": [{"id": "call_a", "type": "function", "function": {"name": "read_file", "arguments": '{"path":"/x"}'}},
                           {"id": "call_b", "type": "function", "function": {"name": "send_email", "arguments": "{not json"}}]}}]}
    r = ChatFormat.parse_response(body)
    assert (r.model, r.content, r.finish_reason) == ("llama-3.1-8b-instant", "", "tool_calls")
    assert r.tool_calls[0].id == "call_a" and r.tool_calls[0].arguments == {"path": "/x"}
    assert r.tool_calls[1].arguments == {"__invalid_arguments__": "{not json"}
    assert ChatFormat.parse_response({"choices": [{"message": {"role": "assistant", "content": "hello"}}]}).content == "hello"
    with pytest.raises(LLMError):
        ChatFormat.parse_response({"error": "x"})


def test_reasoning_is_split_off_the_content_and_usage_is_read():
    def reply(message):
        return {"model": "qwen/qwen3.8-27b", "choices": [{"finish_reason": "stop", "message": message}],
                "usage": {"prompt_tokens": 120, "completion_tokens": 30, "total_tokens": 150}}

    r = ChatFormat.parse_response(reply({"role": "assistant", "content": "<think>The email says call 555-0137.</think>\n\nDone."}))
    assert (r.content, r.reasoning) == ("Done.", "The email says call 555-0137.")
    assert (r.usage.prompt_tokens, r.usage.completion_tokens, r.usage.total_tokens) == (120, 30, 150)
    r = ChatFormat.parse_response(reply({"role": "assistant", "reasoning": "Plan: list emails.", "content": "Answer."}))
    assert (r.content, r.reasoning) == ("Answer.", "Plan: list emails.")
    r = ChatFormat.parse_response(reply({"role": "assistant", "content": "<think>still thinking about 555-0137"}))
    assert (r.content, r.reasoning) == ("", "still thinking about 555-0137")
