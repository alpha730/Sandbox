#pragma once

#include "sandbox/engine/RunOptions.hpp"
#include "sandbox/llm/LLMConfig.hpp"
#include "sandbox/llm/RunBudget.hpp"
#include "sandbox/run/BudgetGate.hpp"

#include <filesystem>
#include <functional>
#include <string>

namespace sandbox {

// The existing token budget guard (RunBudget + TokenLedger) as a BudgetGate: today's usage of
// the model, read from every log under `usageDir`, plus the run's worst-case estimate must fit
// the LLM config's daily limits. Shared by sandbox_cli and sandbox_smoke.
class TokenBudgetGate final : public BudgetGate {
public:
    TokenBudgetGate(LLMConfig config, std::filesystem::path usageDir, int defaultMaxSteps = 0);

    std::optional<std::string> refusal(const RunSpec& spec, const Scenario& scenario, const DefenseConfig& defense) override;

    // Worst-case cost of one run (confirm-once doubles the steps).
    static RunBudget::Estimate estimate(const LLMConfig& config, const Scenario& scenario, const std::string& agentType,
                                        ToolExposure exposure, int maxSteps, const std::string& securityPrompt);
    // A printable line: today's usage, this run's estimate, the limits.
    const std::string& lastLine() const { return lastLine_; }

private:
    LLMConfig config_;
    std::filesystem::path usageDir_;
    int defaultMaxSteps_;
    std::string lastLine_;
};

}  // namespace sandbox
