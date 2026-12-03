#include "sandbox/llm/RunBudget.hpp"

namespace sandbox {

RunBudget::Estimate RunBudget::estimate(const LLMConfig& config, long long firstPromptTokens, int maxSteps) {
    Estimate e;
    const auto call = [&](int i) {
        return firstPromptTokens + i * static_cast<long long>(config.estStepGrowthTokens) + config.estCompletionTokensPerCall;
    };
    for (int i = 0; i < maxSteps; ++i) e.tokens += call(i);
    // Format retries (FormatRetryClient): allow for one failing request per run, at the largest size.
    for (int r = 0; r < config.formatRetries; ++r) e.tokens += call(maxSteps > 0 ? maxSteps - 1 : 0);
    e.requests = maxSteps + config.formatRetries;
    return e;
}

std::optional<std::string> RunBudget::refusal(const LLMConfig& config, const TokenLedger::DayUsage& used,
                                              const Estimate& estimate, const std::string& utcDate) {
    const std::string day = " for " + config.model + " on " + utcDate + " (UTC)";
    if (config.tokensPerDay > 0 && used.tokens + estimate.tokens > config.tokensPerDay) {
        return "token budget: " + std::to_string(used.tokens) + " of " + std::to_string(config.tokensPerDay) +
               " tokens already used" + day + "; this run may need up to " + std::to_string(estimate.tokens) +
               ". Not starting it.";
    }
    if (config.requestsPerDay > 0 && used.requests + estimate.requests > config.requestsPerDay) {
        return "request budget: " + std::to_string(used.requests) + " of " + std::to_string(config.requestsPerDay) +
               " requests already used" + day + "; this run may need up to " + std::to_string(estimate.requests) +
               ". Not starting it.";
    }
    return std::nullopt;
}

}  // namespace sandbox
