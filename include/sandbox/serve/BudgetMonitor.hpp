#pragma once

#include "sandbox/llm/LLMConfig.hpp"
#include "sandbox/serve/RecentApiActivity.hpp"

#include <nlohmann/json.hpp>

#include <chrono>
#include <filesystem>
#include <functional>
#include <mutex>
#include <set>

namespace sandbox {

// GET /api/budget: today's tokens and requests for the configured model (TokenLedger over the
// audit logs, as the budget guard counts them) against the daily limits, and how long ago the
// API was last used by another process. Scans are cached for a few seconds.
class BudgetMonitor {
public:
    using Clock = std::function<std::chrono::system_clock::time_point()>;

    BudgetMonitor(LLMConfig config, std::filesystem::path usageDir, const RecentApiActivity& activity, Clock now);

    nlohmann::json snapshot(const std::set<std::filesystem::path>& ownLogs);

private:
    LLMConfig config_;
    std::filesystem::path usageDir_;
    const RecentApiActivity& activity_;
    Clock now_;
    std::mutex mutex_;
    nlohmann::json cached_;
    std::chrono::steady_clock::time_point cachedAt_{};
};

}  // namespace sandbox
