#include "sandbox/llm/RateLimiter.hpp"

#include <thread>

namespace sandbox {

std::chrono::milliseconds RateLimiter::waitTurn() {
    using namespace std::chrono;
    const auto start = steady_clock::now();
    if (last_) {
        const auto earliest = *last_ + minDelay_;
        if (start < earliest) std::this_thread::sleep_until(earliest);
    }
    last_ = steady_clock::now();
    return duration_cast<milliseconds>(*last_ - start);
}

}  // namespace sandbox
