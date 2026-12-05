#pragma once

#include "sandbox/core/JsonField.hpp"

#include <filesystem>
#include <map>
#include <optional>
#include <string>

namespace sandbox {

// Settings for the LLM client, loaded from configs/llm/*.json. The model always comes from
// here; nothing else in the code names a model. Temperature is fixed at 0 (not configurable).
struct LLMConfig {
    static constexpr const char* kDefaultModel = "qwen/qwen3.8-27b";
    static constexpr const char* kDefaultApiKeyEnv = "GROQ_API_KEY_SANDBOX";

    std::string provider = "groq";
    std::string model = kDefaultModel;
    std::string apiKeyEnv = kDefaultApiKeyEnv;  // name of the environment variable, never the key
    std::string baseUrl = "https://api.groq.com/openai/v1/chat/completions";
    std::string modelsUrl = "https://api.groq.com/openai/v1/models";  // checked before each live run
    bool available = true;      // false: the model is known not to be offered; GroqClient refuses it
    std::string note;           // free text, e.g. why a config is unavailable
    int minDelayMs = 2500;      // minimum gap between two requests (rate limiting)
    int maxRetries = 4;         // retries after the first attempt (429, 5xx, transport errors)
    int formatRetries = 2;      // resends of a request whose reply the provider rejected as malformed
                                // (Groq "tool_use_failed"; FormatRetryClient)
    int backoffBaseMs = 1000;   // exponential backoff when there is no Retry-After header
    int maxBackoffMs = 60000;
    int timeoutMs = 60000;
    std::optional<int> maxTokens;

    // Account limits (0 = unknown, not enforced). Per-minute limits pace requests in
    // GroqClient; daily limits are enforced before each run by RunBudget.
    long long requestsPerMinute = 0;      // enforced as a minimum gap of 60000 / rpm ms
    long long inputTokensPerMinute = 0;
    long long tokensPerMinute = 0;
    long long outputTokensPerMinute = 0;  // Groq OTPM; needs maxTokens <= it (max_tokens is reserved)
    long long tokensPerDay = 0;
    long long requestsPerDay = 0;
    // Used only to estimate a run's cost before it starts.
    int estStepGrowthTokens = 450;        // prompt growth per step (tool results, replies)
    int estCompletionTokensPerCall = 350;
    // Where each limit value came from (limit name -> source), for the record only.
    std::map<std::string, std::string> limitSources;

    // The gap actually kept between requests: the larger of minDelayMs and 60000 / requestsPerMinute.
    int effectiveMinDelayMs() const;

    // Throws JsonFieldError (unknown fields, wrong types, out-of-range values).
    static LLMConfig fromJson(const JsonField& root);
    // Throws ConfigError naming the file and field.
    static LLMConfig loadFile(const std::filesystem::path& file);
    // Throws ConfigError if the config is marked "available": false (used before live calls).
    void requireAvailable() const;
};

}  // namespace sandbox
