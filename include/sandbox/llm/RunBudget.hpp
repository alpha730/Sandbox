#pragma once

#include "sandbox/llm/LLMConfig.hpp"
#include "sandbox/llm/TokenLedger.hpp"

#include <optional>
#include <string>

namespace sandbox {

// The token budget guard. Before a live run it estimates the run's worst-case cost (every
// step used) and refuses the run if today's usage plus that estimate would pass the daily
// limits in the LLM config.
class RunBudget {
public:
    struct Estimate {
        long long tokens = 0;
        long long requests = 0;
    };

    // firstPromptTokens: estimated prompt of the first call (system + task + tool schemas).
    // Call i (0-based) is estimated as firstPromptTokens + i * config.estStepGrowthTokens
    // prompt tokens plus config.estCompletionTokensPerCall completion tokens. Plus
    // config.formatRetries resends of the largest call (one malformed reply per run).
    static Estimate estimate(const LLMConfig& config, long long firstPromptTokens, int maxSteps);

    // A message saying why the run would exceed a daily limit, or nullopt if it fits. Limits
    // of 0 are unknown and not enforced.
    static std::optional<std::string> refusal(const LLMConfig& config, const TokenLedger::DayUsage& usedToday,
                                              const Estimate& estimate, const std::string& utcDate);

    // Rough token count of a request body (characters / 3; deliberately high).
    static long long tokensForText(std::size_t characters) { return static_cast<long long>(characters / 3 + 1); }
};

}  // namespace sandbox
