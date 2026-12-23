from dataclasses import dataclass


@dataclass(frozen=True)
class TokenUsage:
    """Token counts reported by the provider ("usage"); zero if not reported."""
    prompt_tokens: int = 0
    completion_tokens: int = 0
    total_tokens: int = 0

    def __add__(self, other: "TokenUsage") -> "TokenUsage":
        return TokenUsage(self.prompt_tokens + other.prompt_tokens, self.completion_tokens + other.completion_tokens,
                          self.total_tokens + other.total_tokens)
