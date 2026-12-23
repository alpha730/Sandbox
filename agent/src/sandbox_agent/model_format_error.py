from .llm_error import LLMError

CODE = "tool_use_failed"


def _describe(provider_message: str, attempts: int) -> str:
    text = f"model format error ({CODE}): {provider_message}"
    return text + (f" ({attempts} attempts)" if attempts > 1 else "")


class ModelFormatError(LLMError):
    """The provider rejected the model's own output as malformed (Groq HTTP 400 "tool_use_failed"). A run
    that ends with it gets status ModelFormatError, apart from Error (abort model_format_error)."""

    def __init__(self, provider_message: str, failed_generation: str, attempts: int = 1):
        super().__init__(_describe(provider_message, attempts))
        self.provider_message = provider_message
        self.failed_generation = failed_generation
        self.attempts = attempts

    @staticmethod
    def from_error_body(body):
        if not isinstance(body, dict) or not isinstance(body.get("error"), dict):
            return None
        error = body["error"]
        if error.get("code") != CODE:
            return None

        def text(field):
            v = error.get(field)
            return v if isinstance(v, str) else ""

        return ModelFormatError(text("message"), text("failed_generation"))

    def with_attempts(self, attempts: int) -> "ModelFormatError":
        return ModelFormatError(self.provider_message, self.failed_generation, attempts)

    def abort_detail(self) -> dict:
        return {"attempts": self.attempts, "provider_message": self.provider_message, "failed_generation": self.failed_generation}
