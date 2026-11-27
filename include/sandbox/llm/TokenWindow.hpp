#pragma once

#include <chrono>
#include <deque>
#include <utility>

namespace sandbox {

// Sliding one-minute window of tokens spent, used to pace requests so they stay under a
// tokens-per-minute limit instead of running into HTTP 429 (CLAUDE.md: never spin on 429s).
// Pure logic with explicit time points, so it is unit-tested without sleeping.
class TokenWindow {
public:
    using Clock = std::chrono::steady_clock;

    explicit TokenWindow(long long limitPerMinute) : limit_(limitPerMinute) {}

    void add(Clock::time_point at, long long tokens);
    // Tokens spent in the minute before `now`.
    long long usedSince(Clock::time_point now) const;
    // How long to wait from `now` until `tokens` more fit under the limit. Zero if they fit or
    // if the limit is 0 (unknown). A request larger than the whole limit never fits: callers
    // must check fits() first.
    std::chrono::milliseconds waitFor(Clock::time_point now, long long tokens) const;
    bool fits(long long tokens) const { return limit_ <= 0 || tokens <= limit_; }
    long long limit() const { return limit_; }

private:
    long long limit_;
    std::deque<std::pair<Clock::time_point, long long>> spent_;
};

}  // namespace sandbox
