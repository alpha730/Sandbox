#include "sandbox/llm/RetryPolicy.hpp"

#include "sandbox/core/TextUtil.hpp"

#include <algorithm>
#include <cstdlib>

namespace sandbox {

using std::chrono::milliseconds;

RetryPolicy::RetryPolicy(int maxRetries, milliseconds baseDelay, milliseconds maxDelay)
    : maxRetries_(maxRetries), baseDelay_(baseDelay), maxDelay_(maxDelay) {}

std::optional<milliseconds> RetryPolicy::parseRetryAfter(const std::string& header) {
    const std::string value = text::trim(header);
    if (value.empty()) return std::nullopt;
    char* end = nullptr;
    const double seconds = std::strtod(value.c_str(), &end);
    if (end == value.c_str() || *end != '\0' || seconds < 0) return std::nullopt;
    return milliseconds(static_cast<long long>(seconds * 1000.0 + 0.5));
}

milliseconds RetryPolicy::backoff(int retriesSoFar) const {
    const int shift = std::min(retriesSoFar, 20);
    const long long delay = baseDelay_.count() * (1LL << shift);
    return milliseconds(std::min(delay, static_cast<long long>(maxDelay_.count())));
}

bool RetryPolicy::mentionsDailyLimit(const std::string& responseBody) {
    return text::containsAny(responseBody, {"per day", "(TPD)", "(RPD)", "daily"});
}

bool RetryPolicy::saysRequestTooLarge(const std::string& responseBody) {
    return responseBody.find("Request too large") != std::string::npos;
}

std::optional<milliseconds> RetryPolicy::parseDuration(const std::string& raw) {
    const std::string s = text::trim(raw);
    if (s.empty()) return std::nullopt;
    double total = 0;
    std::size_t i = 0;
    while (i < s.size()) {
        char* end = nullptr;
        const double value = std::strtod(s.c_str() + i, &end);
        if (end == s.c_str() + i || value < 0) return std::nullopt;
        i = static_cast<std::size_t>(end - s.c_str());
        if (s.compare(i, 2, "ms") == 0) { total += value; i += 2; }
        else if (i < s.size() && s[i] == 'h') { total += value * 3600000; ++i; }
        else if (i < s.size() && s[i] == 'm') { total += value * 60000; ++i; }
        else if (i < s.size() && s[i] == 's') { total += value * 1000; ++i; }
        else return std::nullopt;
    }
    return milliseconds(static_cast<long long>(total + 0.5));
}

RetryPolicy::Decision RetryPolicy::decide(int retriesSoFar, long httpStatus, const std::string& retryAfterHeader,
                                          const std::string& responseBody) const {
    const bool retryable = httpStatus == 429 || httpStatus == 0 || httpStatus >= 500;
    if (!retryable) return {false, milliseconds(0), "HTTP " + std::to_string(httpStatus) + " is not retryable"};
    if (httpStatus == 429 && mentionsDailyLimit(responseBody)) {
        return {false, milliseconds(0), "429 names a daily limit; stopping instead of waiting"};
    }
    if (httpStatus == 429 && saysRequestTooLarge(responseBody)) {
        return {false, milliseconds(0), "429: the request alone exceeds a per-minute limit (check maxTokens); "
                                        "retrying cannot help"};
    }
    if (retriesSoFar >= maxRetries_) {
        return {false, milliseconds(0), "gave up after " + std::to_string(maxRetries_) + " retries"};
    }
    if (httpStatus == 429) {
        if (const auto after = parseRetryAfter(retryAfterHeader)) {
            if (*after > maxDelay_) {
                return {false, milliseconds(0), "429 asks to wait " + std::to_string(after->count() / 1000) +
                                                    " s, more than maxBackoffMs; stopping instead of waiting"};
            }
            return {true, *after, "429: waiting Retry-After"};
        }
        return {true, backoff(retriesSoFar), "429 without Retry-After: backoff"};
    }
    return {true, backoff(retriesSoFar), httpStatus == 0 ? "transport error: backoff" : "server error: backoff"};
}

}  // namespace sandbox
