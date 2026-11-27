#pragma once

#include <chrono>
#include <optional>

namespace sandbox {

// Enforces a minimum delay between consecutive requests (free-tier rate limits).
class RateLimiter {
public:
    explicit RateLimiter(std::chrono::milliseconds minDelay) : minDelay_(minDelay) {}

    // Sleeps until at least minDelay has passed since the previous call, then returns the
    // time actually waited.
    std::chrono::milliseconds waitTurn();

private:
    std::chrono::milliseconds minDelay_;
    std::optional<std::chrono::steady_clock::time_point> last_;
};

}  // namespace sandbox
