from dataclasses import dataclass, field

from .token_usage import TokenUsage


@dataclass
class LLMResponse:
    """One model reply, parsed: the text (reasoning removed) and/or tool calls, plus the raw body.
    reasoning is for the log only; it never becomes the answer or part of the conversation."""
    content: str = ""
    reasoning: str = ""
    usage: TokenUsage = field(default_factory=TokenUsage)
    tool_calls: list = field(default_factory=list)
    finish_reason: str = ""
    model: str = ""
    raw: object = None
    latency_ms: int = 0
