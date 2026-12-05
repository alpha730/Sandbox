#pragma once

#include <chrono>
#include <condition_variable>
#include <mutex>

namespace sandbox {

// Signals from the control panel to a running run: stop it, or skip the remaining replay
// delays. sleepFor() waits between steps and wakes early on either.
class RunSignals {
public:
    void requestStop();
    bool stopRequested() const;
    void fastForward();  // no more delays (a replay that has diverged is not worth watching)

    // Waits `delay` (0 when fast-forwarding). Returns false if a stop was requested.
    bool sleepFor(std::chrono::milliseconds delay);

private:
    mutable std::mutex mutex_;
    std::condition_variable wake_;
    bool stop_ = false;
    bool fastForward_ = false;
};

}  // namespace sandbox
