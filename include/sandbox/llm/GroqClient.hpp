#pragma once

// GroqClient lives in the separate sandbox_llm_http library, the only target that links cpr.
// This header deliberately exposes no cpr types.

#include "sandbox/audit/EventBus.hpp"
#include "sandbox/llm/LLMClient.hpp"
#include "sandbox/llm/LLMConfig.hpp"
#include "sandbox/llm/RateLimiter.hpp"
#include "sandbox/llm/RetryPolicy.hpp"
#include "sandbox/llm/TokenWindow.hpp"

#include <string>

namespace sandbox {

// Calls Groq's OpenAI-compatible chat-completions endpoint.
//  - Model, URL, delays and retry limits come from LLMConfig; temperature is always 0.
//  - Only our own function tools are sent (ChatFormat refuses anything else).
//  - The API key is read from the environment variable named by config.apiKeyEnv. It is never
//    logged, printed or included in an error message.
//  - Every HTTP attempt is published as an LLMRequest / LLMResponse event pair (exact body,
//    model id, attempt number, status, latency, rate-limit headers, extracted reasoning and
//    token usage).
//  - requireModelAvailable() checks the account's model list; callers run it before each
//    live run.
//  - Requests are paced to stay under the per-minute token limits (config
//    inputTokensPerMinute / tokensPerMinute, and the x-ratelimit-remaining-tokens header), so
//    429s are the exception; see RetryPolicy for what happens when one arrives anyway.
class GroqClient final : public LLMClient {
public:
    // Throws ConfigError naming the variable if it is missing or empty, and if the config is
    // marked "available": false.
    GroqClient(LLMConfig config, EventBus* events);

    // GETs config.modelsUrl and throws ConfigError if config.model is not listed (LLMError if
    // the list cannot be fetched). Published as a ModelCheck event.
    void requireModelAvailable();

    LLMResponse complete(const std::vector<Message>& messages, const std::vector<nlohmann::json>& tools) override;
    std::string modelId() const override { return config_.model; }

private:
    struct HttpReply {
        long status = 0;            // 0 = transport error
        std::string body;
        std::string retryAfter;
        nlohmann::json headers = nlohmann::json::object();
        std::string transportError;
        long long latencyMs = 0;
    };

    static std::string readApiKey(const std::string& variable);
    static LLMConfig requireAvailable(LLMConfig config);
    HttpReply post(const std::string& body) const;
    LLMResponse parseSuccess(const HttpReply& reply) const;
    long long estimateInputTokens(std::size_t bodyChars) const;
    void paceFor(long long inputTokens);
    void recordUsage(const HttpReply& reply, std::size_t bodyChars);
    void publishRequest(int attempt, const nlohmann::json& body);
    void publishResponse(int attempt, const HttpReply& reply);
    nlohmann::json withoutKey(const nlohmann::json& value) const;
    std::string withoutKey(const std::string& text) const;

    LLMConfig config_;
    std::string apiKey_;
    EventBus* events_;
    RetryPolicy retry_;
    RateLimiter limiter_;
    TokenWindow inputWindow_;
    TokenWindow totalWindow_;
    double charsPerToken_ = 3.0;  // calibrated from each reply's prompt_tokens
    long long serverRemainingTokens_ = -1;  // from x-ratelimit-remaining-tokens (-1 = unknown)
    std::chrono::steady_clock::time_point serverResetAt_{};
};

}  // namespace sandbox
