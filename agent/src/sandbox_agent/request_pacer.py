"""How long to wait before the next request so it stays under every per-minute token limit (port of
C++ RequestPacer): input tokens, total tokens (prompt + the expected completion), output tokens
(Groq OTPM: max_tokens is reserved up front, as Groq does) and the server's own count
(x-ratelimit-remaining-tokens and its reset time). Pure logic with explicit times.
Also the server's request count (RequestAllowance: x-ratelimit-*-requests), so a request is not sent
when the per-day request limit has none left; that part is not in C++ (design §13, Phase 6)."""
from .llm_config import LLMConfig
from .llm_error import LLMError
from .pacer_wait import PacerWait  # noqa: F401  (re-exported: callers import it from here)
from .request_allowance import RequestAllowance
from .token_window import TokenWindow


class RequestPacer:

    def __init__(self, config: LLMConfig):
        self._est_completion = config.est_completion_tokens_per_call
        self.output_reserve = config.max_tokens if config.output_tokens_per_minute > 0 and config.max_tokens else 0
        self._input = TokenWindow(config.input_tokens_per_minute)
        self._total = TokenWindow(config.tokens_per_minute)
        self._output = TokenWindow(config.output_tokens_per_minute)
        self._server_remaining = -1
        self._server_reset_at = 0.0
        self.requests = RequestAllowance()

    def require_fits(self, input_tokens: int) -> None:
        if not self._input.fits(input_tokens):
            raise LLMError(f"request of about {input_tokens} input tokens exceeds the per-minute limit of {self._input.limit}")
        if not self._output.fits(self.output_reserve):
            raise LLMError(f"max_tokens {self.output_reserve} exceeds the output tokens per minute limit of {self._output.limit}")

    def next_wait(self, now: float, input_tokens: int) -> PacerWait:
        total = input_tokens + self._est_completion
        best = PacerWait(0, "")

        def consider(delay, reason):
            nonlocal best
            if delay > best.delay_ms:
                best = PacerWait(delay, reason)

        consider(self._input.wait_ms(now, input_tokens), "input-token pacing")
        consider(self._total.wait_ms(now, total), "total-token pacing")
        if self.output_reserve > 0:
            consider(self._output.wait_ms(now, self.output_reserve), "output-token pacing")
        if self._server_remaining >= 0 and total > self._server_remaining and self._server_reset_at > now:
            consider(int((self._server_reset_at - now) * 1000) + 250, "the server's token count")
        request_wait = self.requests.wait(now, 1, "the next request")
        consider(request_wait.delay_ms, request_wait.reason)
        return best

    def record_server_tokens(self, now: float, remaining: int, reset_in_ms: int) -> None:
        self._server_remaining = remaining
        self._server_reset_at = now + reset_in_ms / 1000.0

    def record_reply(self, now: float, prompt_tokens: int, total_tokens: int, completion_tokens: int) -> None:
        self._input.add(now, prompt_tokens)
        self._total.add(now, total_tokens)
        self._output.add(now, completion_tokens)
