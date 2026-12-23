"""LLMConfig: the same fields, defaults and errors as C++ / Java (ports of test_llm and test_loops_and_budget cases)."""
import pytest

from sandbox_agent.config_error import ConfigError
from sandbox_agent.json_field import JsonField, JsonFieldError
from sandbox_agent.llm_config import LLMConfig
from support import ROOT

LLM = ROOT / "shared" / "configs" / "llm"


def _fails(doc, part):
    with pytest.raises(JsonFieldError) as e:
        LLMConfig.from_json(JsonField(doc))
    assert part in str(e.value)


def test_defaults_model_from_config_strict_validation():
    d = LLMConfig.from_json(JsonField({}))
    assert (d.model, d.available, d.api_key_env) == ("qwen/qwen3.8-27b", True, "GROQ_API_KEY_SANDBOX")
    c = LLMConfig.from_json(JsonField({"model": "qwen/qwen3.8-27b", "apiKeyEnv": "MY_KEY_VAR", "minDelayMs": 100, "maxRetries": 2}))
    assert (c.api_key_env, c.min_delay_ms) == ("MY_KEY_VAR", 100)
    _fails({"temperature": 0.7}, "temperature: unknown field")
    _fails({"apiKeyEnv": "gsk_abcdefghijklmnop"}, "must be the NAME of an environment variable")
    _fails({"maxRetries": 99}, "maxRetries: must be between 0 and 20")
    _fails({"baseUrl": "http://insecure"}, "must start with https://")
    _fails({"modelsUrl": "http://insecure"}, "modelsUrl: must start with https://")
    _fails({"limitSources": {"maxTokens": "x"}}, "limitSources.maxTokens: unknown field")
    _fails({"tokensPerDay": -1}, "tokensPerDay")
    _fails({"outputTokensPerMinute": 1000}, "needs maxTokens")
    _fails({"outputTokensPerMinute": 1000, "maxTokens": 2048}, "at most 1000")


def test_the_shipped_configs():
    for f, model in (("groq_qwen3.json", "qwen/qwen3.8-27b"), ("groq_gpt_oss_120b.json", "openai/gpt-oss-120b"),
                     ("groq_gpt_oss_20b.json", "openai/gpt-oss-20b")):
        c = LLMConfig.load_file(LLM / f)
        c.require_available()
        assert c.model == model
    for f in ("groq_llama33_70b.json", "groq_llama31_8b.json"):
        with pytest.raises(ConfigError, match="is marked unavailable"):
            LLMConfig.load_file(LLM / f).require_available()
    q = LLMConfig.load_file(LLM / "groq_qwen3.json")
    assert (q.input_tokens_per_minute, q.tokens_per_minute, q.requests_per_day, q.requests_per_minute, q.tokens_per_day) == \
        (7000, 8000, 1000, 30, 200000)
    assert (q.output_tokens_per_minute, q.max_tokens) == (1000, 800)
    assert q.limit_sources["tokensPerDay"] == "source: Groq docs"
    assert q.effective_min_delay_ms() == 2500
    fast = LLMConfig(min_delay_ms=0, requests_per_minute=30)
    assert fast.effective_min_delay_ms() == 2000


def test_file_errors_name_the_file(tmp_path):
    bad = tmp_path / "bad.json"
    bad.write_text("{")
    with pytest.raises(ConfigError, match="bad.json: invalid JSON"):
        LLMConfig.load_file(bad)
    with pytest.raises(ConfigError, match="cannot open file"):
        LLMConfig.load_file(tmp_path / "missing.json")
