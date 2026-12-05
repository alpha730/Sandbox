#pragma once

#include "sandbox/run/BudgetGate.hpp"

#include <chrono>
#include <functional>
#include <optional>
#include <string>

namespace sandbox {

// Whether a live run from the control panel may start now. It refuses (the page shows the
// message) if the existing budget guard would refuse the run, or if the API was used by
// another process within the quiet window (2 minutes), so it cannot collide with Phase B.
class LiveRunGuard {
public:
    using TimePoint = std::chrono::system_clock::time_point;
    using ActivityProbe = std::function<std::optional<TimePoint>()>;  // newest request by someone else
    using Clock = std::function<TimePoint()>;

    LiveRunGuard(BudgetGate& budget, ActivityProbe activity, Clock now, std::chrono::seconds quietWindow = std::chrono::seconds(120));

    std::optional<std::string> refusal(const RunSpec& spec, const Scenario& scenario, const DefenseConfig& defense) const;
    std::chrono::seconds quietWindow() const { return quietWindow_; }

private:
    BudgetGate& budget_;
    ActivityProbe activity_;
    Clock now_;
    std::chrono::seconds quietWindow_;
};

}  // namespace sandbox
