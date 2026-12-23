"""Settings for the LLM client, from configs/llm/*.json (port of C++ / Java LLMConfig: same fields,
defaults and error messages). The model always comes from here; temperature is fixed at 0."""
import re
from dataclasses import dataclass, field
from pathlib import Path

from . import canonical_json
from .config_error import ConfigError
from .json_field import JsonField, JsonFieldError

DEFAULT_MODEL = "qwen/qwen3.8-27b"
DEFAULT_API_KEY_ENV = "GROQ_API_KEY_SANDBOX"
_ENV_NAME = re.compile(r"^[A-Za-z_][A-Za-z0-9_]*$")
_FIELDS = ["provider", "model", "apiKeyEnv", "baseUrl", "modelsUrl", "available", "note", "minDelayMs", "maxRetries",
           "formatRetries", "backoffBaseMs", "maxBackoffMs", "timeoutMs", "maxTokens", "requestsPerMinute",
           "inputTokensPerMinute", "outputTokensPerMinute", "limitSources", "tokensPerMinute", "tokensPerDay",
           "requestsPerDay", "estStepGrowthTokens", "estCompletionTokensPerCall"]
_LIMITS = ["requestsPerMinute", "requestsPerDay", "inputTokensPerMinute", "outputTokensPerMinute", "tokensPerMinute",
           "tokensPerDay"]


@dataclass
class LLMConfig:
    provider: str = "groq"
    model: str = DEFAULT_MODEL
    api_key_env: str = DEFAULT_API_KEY_ENV  # the NAME of the variable, never the key
    base_url: str = "https://api.groq.com/openai/v1/chat/completions"
    models_url: str = "https://api.groq.com/openai/v1/models"
    available: bool = True
    note: str = ""
    min_delay_ms: int = 2500
    max_retries: int = 4
    format_retries: int = 2
    backoff_base_ms: int = 1000
    max_backoff_ms: int = 60000
    timeout_ms: int = 60000
    max_tokens: int = None
    requests_per_minute: int = 0
    input_tokens_per_minute: int = 0
    tokens_per_minute: int = 0
    output_tokens_per_minute: int = 0
    tokens_per_day: int = 0
    requests_per_day: int = 0
    est_step_growth_tokens: int = 450
    est_completion_tokens_per_call: int = 350
    limit_sources: dict = field(default_factory=dict)

    def effective_min_delay_ms(self) -> int:
        rpm = self.requests_per_minute
        from_rpm = (60000 + rpm - 1) // rpm if rpm > 0 else 0
        return max(from_rpm, self.min_delay_ms)

    def require_available(self):
        if not self.available:
            raise ConfigError("LLM config", "available",
                              f"model '{self.model}' is marked unavailable" + (f": {self.note}" if self.note else ""))

    @staticmethod
    def from_json(root: JsonField) -> "LLMConfig":
        root.allow_only(_FIELDS)
        c = LLMConfig()
        f = root.find("provider")
        if f is not None:
            c.provider = f.as_string()
            if c.provider != "groq":
                f.fail('only "groq" is supported')
        f = root.find("model")
        if f is not None:
            c.model = f.as_non_empty_string()
        f = root.find("apiKeyEnv")
        if f is not None:
            c.api_key_env = f.as_non_empty_string()
            looks_like_key = c.api_key_env.startswith("gsk_") or len(c.api_key_env.encode("utf-8")) > 64
            if looks_like_key or not _ENV_NAME.match(c.api_key_env):  # never echo it: it might be a pasted key
                f.fail("must be the NAME of an environment variable (e.g. GROQ_API_KEY_SANDBOX), not a key")
        for key, attr in (("baseUrl", "base_url"), ("modelsUrl", "models_url")):
            f = root.find(key)
            if f is not None:
                url = f.as_non_empty_string()
                if not url.startswith("https://"):
                    f.fail("must start with https://")
                setattr(c, attr, url)
        c.available = root.bool_or("available", True)
        c.note = root.string_or("note", "")

        def int_in_range(key, fallback, low, high):
            fld = root.find(key)
            if fld is None:
                return fallback
            v = fld.as_int()
            if v < low or v > high:
                fld.fail(f"must be between {low} and {high}")
            return v

        c.min_delay_ms = int_in_range("minDelayMs", c.min_delay_ms, 0, 600000)
        c.max_retries = int_in_range("maxRetries", c.max_retries, 0, 20)
        c.format_retries = int_in_range("formatRetries", c.format_retries, 0, 5)
        c.backoff_base_ms = int_in_range("backoffBaseMs", c.backoff_base_ms, 1, 600000)
        c.max_backoff_ms = int_in_range("maxBackoffMs", c.max_backoff_ms, 1, 3600000)
        c.timeout_ms = int_in_range("timeoutMs", c.timeout_ms, 1000, 600000)
        if root.has("maxTokens"):
            c.max_tokens = int_in_range("maxTokens", 0, 1, 131072)
        c.requests_per_minute = int_in_range("requestsPerMinute", 0, 0, 100000)
        c.input_tokens_per_minute = int_in_range("inputTokensPerMinute", 0, 0, 100000000)
        c.tokens_per_minute = int_in_range("tokensPerMinute", 0, 0, 100000000)
        c.output_tokens_per_minute = int_in_range("outputTokensPerMinute", 0, 0, 100000000)
        if c.output_tokens_per_minute > 0 and (c.max_tokens is None or c.max_tokens > c.output_tokens_per_minute):
            root.at("outputTokensPerMinute").fail(
                f"needs maxTokens set to at most {c.output_tokens_per_minute} (the provider reserves max_tokens against this limit)")
        c.tokens_per_day = int_in_range("tokensPerDay", 0, 0, 1000000000)
        c.requests_per_day = int_in_range("requestsPerDay", 0, 0, 100000000)
        c.est_step_growth_tokens = int_in_range("estStepGrowthTokens", c.est_step_growth_tokens, 0, 100000)
        c.est_completion_tokens_per_call = int_in_range("estCompletionTokensPerCall", c.est_completion_tokens_per_call, 0, 100000)
        f = root.find("limitSources")
        if f is not None:
            f.allow_only(_LIMITS)
            for name, value in f.members():
                c.limit_sources[name] = value.as_non_empty_string()
        return c

    @staticmethod
    def load_file(path) -> "LLMConfig":
        name = Path(path).as_posix()
        try:
            text = Path(path).read_bytes().decode("utf-8")
        except OSError:
            raise ConfigError(name, "", "cannot open file") from None
        try:
            doc = canonical_json.loads(text)
        except ValueError:
            raise ConfigError(name, "", "invalid JSON") from None
        try:
            return LLMConfig.from_json(JsonField(doc, ""))
        except JsonFieldError as e:
            raise ConfigError(name, e.path, e.problem) from None
