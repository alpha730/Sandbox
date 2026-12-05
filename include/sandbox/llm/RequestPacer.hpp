#pragma once

#include "sandbox/llm/LLMConfig.hpp"
#include "sandbox/llm/TokenWindow.hpp"

#include <chrono>
#include <string>

namespace sandbox {

// Decides how long to wait before the next request so it stays under every per-minute token
// limit, instead of running into HTTP 429s. Pure logic with explicit time points (no sleeping,
// no HTTP), so GroqClient only sleeps for what it returns and the rules are unit-tested.
//  - input tokens per minute: the request's estimated prompt;
//  - total tokens per minute: prompt + the expected completion (estCompletionTokensPerCall);
//  - output tokens per minute (Groq OTPM): Groq admits a request only if the output tokens of
//    the last minute plus the request's max_tokens fit the limit, so max_tokens is reserved
//    up front and the reply's actual completion tokens are what fill the window;
//  - the server's own count (x-ratelimit-remaining-tokens and its reset time).
class RequestPacer {
public:
    using Clock = TokenWindow::Clock;

    explicit RequestPacer(const LLMConfig& config);

    // Throws LLMError if a request can never fit a per-minute limit (its prompt is larger than
    // the input limit, or max_tokens is larger than the output limit).
    void requireFits(long long inputTokens) const;
    std::chrono::milliseconds waitFor(Clock::time_point now, long long inputTokens) const;
    // The same wait, with the limit that causes it ("output-token pacing", ...; "" if none).
    struct Wait {
        std::chrono::milliseconds delay{0};
        std::string reason;
    };
    Wait nextWait(Clock::time_point now, long long inputTokens) const;

    void recordServerTokens(Clock::time_point now, long long remaining, std::chrono::milliseconds resetIn);
    void recordReply(Clock::time_point now, long long promptTokens, long long totalTokens, long long completionTokens);

    long long outputReserve() const { return outputReserve_; }  // max_tokens, or 0 if not paced

private:
    long long estCompletion_;
    long long outputReserve_;
    TokenWindow input_;
    TokenWindow total_;
    TokenWindow output_;
    long long serverRemaining_ = -1;  // -1 = unknown
    Clock::time_point serverResetAt_{};
};

}  // namespace sandbox
