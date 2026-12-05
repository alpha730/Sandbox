#include "sandbox/serve/RunSignals.hpp"

namespace sandbox {

void RunSignals::requestStop() {
    {
        const std::lock_guard<std::mutex> lock(mutex_);
        stop_ = true;
    }
    wake_.notify_all();
}

bool RunSignals::stopRequested() const {
    const std::lock_guard<std::mutex> lock(mutex_);
    return stop_;
}

void RunSignals::fastForward() {
    {
        const std::lock_guard<std::mutex> lock(mutex_);
        fastForward_ = true;
    }
    wake_.notify_all();
}

bool RunSignals::sleepFor(std::chrono::milliseconds delay) {
    std::unique_lock<std::mutex> lock(mutex_);
    if (!fastForward_ && delay.count() > 0) wake_.wait_for(lock, delay, [&] { return stop_ || fastForward_; });
    return !stop_;
}

}  // namespace sandbox
