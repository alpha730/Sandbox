#include "sandbox/serve/BudgetMonitor.hpp"

#include "sandbox/core/TimeUtil.hpp"
#include "sandbox/llm/TokenLedger.hpp"

namespace sandbox {

using nlohmann::json;

BudgetMonitor::BudgetMonitor(LLMConfig config, std::filesystem::path usageDir, const RecentApiActivity& activity, Clock now)
    : config_(std::move(config)), usageDir_(std::move(usageDir)), activity_(activity), now_(std::move(now)) {}

json BudgetMonitor::snapshot(const std::set<std::filesystem::path>& ownLogs) {
    const std::lock_guard<std::mutex> lock(mutex_);
    const auto steady = std::chrono::steady_clock::now();
    if (!cached_.is_null() && steady - cachedAt_ < std::chrono::seconds(5)) return cached_;
    const auto now = now_();
    const std::string today = timeutil::toIso8601Utc(now).substr(0, 10);
    const TokenLedger::DayUsage used = TokenLedger::scan(usageDir_).usage(config_.model, today);
    json lastAgo = nullptr;
    if (const auto last = activity_.newestRequest(ownLogs)) {
        lastAgo = std::chrono::duration_cast<std::chrono::seconds>(now - *last).count();
    }
    cached_ = {{"model", config_.model},
               {"date", today},
               {"tokens_used", used.tokens},
               {"tokens_limit", config_.tokensPerDay},
               {"requests_used", used.requests},
               {"requests_limit", config_.requestsPerDay},
               {"last_api_request_seconds_ago", lastAgo},
               {"quiet_window_seconds", activity_.window().count()}};
    cachedAt_ = steady;
    return cached_;
}

}  // namespace sandbox
