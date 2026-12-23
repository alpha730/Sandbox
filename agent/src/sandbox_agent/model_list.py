from .config_error import ConfigError
from .llm_error import LLMError


class ModelList:
    """The account's model list (GET .../models: {"data": [{"id": ...}]}), as C++ ModelList."""

    @staticmethod
    def parse_ids(body) -> list:
        if not isinstance(body, dict) or not isinstance(body.get("data"), list):
            raise LLMError('model list response has no "data" array')
        return sorted(e["id"] for e in body["data"] if isinstance(e, dict) and isinstance(e.get("id"), str))

    @staticmethod
    def require_listed(model: str, ids: list) -> None:
        if model not in ids:
            raise ConfigError("LLM config", "model", f"model '{model}' is not in this account's model list; available: {', '.join(ids)}")
