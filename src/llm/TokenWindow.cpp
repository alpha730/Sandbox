#include "sandbox/llm/TokenWindow.hpp"

namespace sandbox {

using namespace std::chrono;

void TokenWindow::add(Clock::time_point at, long long tokens) {
    if (tokens > 0) spent_.emplace_back(at, tokens);
}

long long TokenWindow::usedSince(Clock::time_point now) const {
    long long used = 0;
    for (const auto& [at, tokens] : spent_) {
        if (now - at < minutes(1)) used += tokens;
    }
    return used;
}

milliseconds TokenWindow::waitFor(Clock::time_point now, long long tokens) const {
    if (limit_ <= 0) return milliseconds(0);
    long long used = usedSince(now);
    if (used + tokens <= limit_) return milliseconds(0);
    // Wait until enough of the oldest spending has left the window.
    for (const auto& [at, spent] : spent_) {
        if (now - at >= minutes(1)) continue;
        used -= spent;
        if (used + tokens <= limit_) {
            return duration_cast<milliseconds>(at + minutes(1) - now) + milliseconds(250);  // small safety margin
        }
    }
    return duration_cast<milliseconds>(minutes(1));
}

}  // namespace sandbox
