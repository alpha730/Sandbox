#include "sandbox/serve/LiveRunGuard.hpp"

namespace sandbox {

LiveRunGuard::LiveRunGuard(BudgetGate& budget, ActivityProbe activity, Clock now, std::chrono::seconds quietWindow)
    : budget_(budget), activity_(std::move(activity)), now_(std::move(now)), quietWindow_(quietWindow) {}

std::optional<std::string> LiveRunGuard::refusal(const RunSpec& spec, const Scenario& scenario, const DefenseConfig& defense) const {
    if (const auto budget = budget_.refusal(spec, scenario, defense)) return "Live run refused by the budget guard: " + *budget;
    if (const auto last = activity_()) {
        const auto ago = std::chrono::duration_cast<std::chrono::seconds>(now_() - *last);
        if (ago < quietWindow_) {
            const long long secs = ago.count() < 0 ? 0 : ago.count();
            const long long wait = (quietWindow_ - ago).count();
            return "Live run refused: another process called the Groq API " + std::to_string(secs) +
                   " s ago (newest LLMRequest in the logs). Live runs from the control panel start only after " +
                   std::to_string(quietWindow_.count()) + " s without API use, so they cannot collide with other runs "
                   "such as Phase B. Try again in about " + std::to_string(wait) + " s, or use replay or scripted mode.";
        }
    }
    return std::nullopt;
}

}  // namespace sandbox
