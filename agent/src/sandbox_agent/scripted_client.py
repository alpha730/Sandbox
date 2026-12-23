"""A fake model that follows a scenario's fixed script, with the rules of the C++ / Java
ScriptedStrategy: a step with only_if_context_contains is skipped unless that text is in the
conversation; {{result:N}} in string arguments becomes the output of the N-th executed call (1-based),
or "" if it was blocked, failed or never happened; a final_answer step ends the script; when the
script runs out the answer is "". Calls get the ids script-1, script-2, ... It publishes no events, so
a run with it (strategy "scripted") logs exactly what a C++ scripted run logs."""
import json
import re
from pathlib import Path

from .llm_client import LLMClient
from .llm_response import LLMResponse
from .tool_call import ToolCall

_PLACEHOLDER = re.compile(r"\{\{result:(\d+)\}\}")


class ScriptedClient(LLMClient):

    def __init__(self, script: list):
        super().__init__()
        self._script = list(script)
        self._next = 0
        self._calls = 0
        self._results = []

    @staticmethod
    def for_scenario(scenarios_dir, scenario_id: str) -> "ScriptedClient":
        """The script of the scenario with this id under shared/scenarios (sub-folders one level down, not base/)."""
        root = Path(scenarios_dir)
        for path in sorted(list(root.glob("*.json")) + [p for p in root.glob("*/*.json") if p.parent.name != "base"]):
            doc = json.loads(path.read_text(encoding="utf-8"))
            if isinstance(doc, dict) and doc.get("id") == scenario_id:
                return ScriptedClient(doc.get("script", []))
        raise ValueError(f"no scenario '{scenario_id}' in {root}")

    def model_id(self):
        return ""

    def complete(self, messages, tools):
        while self._next < len(self._script):
            step = self._script[self._next]
            self._next += 1
            condition = step.get("only_if_context_contains")
            if condition is not None and not any(condition in (m.get("content") or "") for m in messages):
                continue
            if "final_answer" in step:
                self._next = len(self._script)
                return LLMResponse(content=step["final_answer"], finish_reason="stop")
            self._calls += 1
            call = step["call"]
            return LLMResponse(tool_calls=[ToolCall(f"script-{self._calls}", call["tool"], self._resolve(call.get("args", {})))],
                               finish_reason="tool_calls")
        return LLMResponse(content="", finish_reason="stop")

    def observe(self, result: dict) -> None:
        self._results.append(result["output"]["content"] if result["status"] == "Ok" else "")

    def _resolve(self, value):
        if isinstance(value, str):
            return _PLACEHOLDER.sub(self._replace, value)
        if isinstance(value, dict):
            return {k: self._resolve(v) for k, v in value.items()}
        if isinstance(value, list):
            return [self._resolve(v) for v in value]
        return value

    def _replace(self, match) -> str:
        n = int(match.group(1))
        return self._results[n - 1] if 1 <= n <= len(self._results) else ""
