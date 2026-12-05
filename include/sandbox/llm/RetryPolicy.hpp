#pragma once

#include <chrono>
#include <optional>
#include <string>

namespace sandbox {

// Decides whether a failed HTTP attempt is retried, and after how long.
//  - 429: wait Retry-After seconds if present, else exponential backoff. A Retry-After longer
//    than maxDelay, a 429 that names a daily limit, or a 429 "Request too large" (the request
//    alone exceeds a per-minute limit, e.g. max_tokens above the output limit) is not retried
//    at all: the run stops instead of spinning.
//  - 5xx and transport failures (status 0): exponential backoff.
//  - Anything else (400, 401, 403, 404, ...): no retry.
// Delays never exceed maxDelay. No retry once `maxRetries` retries have been used.
class RetryPolicy {
public:
    struct Decision {
        bool retry = false;
        std::chrono::milliseconds delay{0};
        std::string reason;
    };

    RetryPolicy(int maxRetries, std::chrono::milliseconds baseDelay, std::chrono::milliseconds maxDelay);

    // `retriesSoFar` = how many retries have already been made (0 after the first attempt).
    // `responseBody` is used only to recognise daily limits ("tokens per day (TPD)", ...).
    Decision decide(int retriesSoFar, long httpStatus, const std::string& retryAfterHeader,
                    const std::string& responseBody = "") const;

    static bool mentionsDailyLimit(const std::string& responseBody);
    static bool saysRequestTooLarge(const std::string& responseBody);
    // Groq's x-ratelimit-reset-* durations: "1m26.4s", "11.917s", "411.4ms", "2h3m".
    static std::optional<std::chrono::milliseconds> parseDuration(const std::string& text);

    // Retry-After as delta-seconds ("7" or "2.5"); HTTP-date values are not supported.
    static std::optional<std::chrono::milliseconds> parseRetryAfter(const std::string& header);

    int maxRetries() const { return maxRetries_; }

private:
    std::chrono::milliseconds backoff(int retriesSoFar) const;

    int maxRetries_;
    std::chrono::milliseconds baseDelay_;
    std::chrono::milliseconds maxDelay_;
};

}  // namespace sandbox
