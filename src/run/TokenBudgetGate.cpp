#include "sandbox/run/TokenBudgetGate.hpp"

#include "sandbox/agents/AgentFactory.hpp"
#include "sandbox/agents/ScriptedStrategy.hpp"
#include "sandbox/core/TimeUtil.hpp"
#include "sandbox/llm/ChatFormat.hpp"
#include "sandbox/llm/TokenLedger.hpp"
#include "sandbox/tools/ToolRegistry.hpp"

namespace sandbox {

TokenBudgetGate::TokenBudgetGate(LLMConfig config, std::filesystem::path usageDir, int defaultMaxSteps)
    : config_(std::move(config)), usageDir_(std::move(usageDir)), defaultMaxSteps_(defaultMaxSteps) {}

RunBudget::Estimate TokenBudgetGate::estimate(const LLMConfig& config, const Scenario& scenario, const std::string& agentType,
                                              ToolExposure exposure, int maxSteps, const std::string& securityPrompt) {
    auto probe = AgentFactory::create(agentType, std::make_unique<ScriptedStrategy>(std::vector<ScriptStep>{}), securityPrompt);
    probe->start(scenario.task().userPrompt);
    const ToolRegistry tools = ToolRegistry::forSuite(scenario.suite());
    const auto schemas = exposure == ToolExposure::All ? tools.allSchemas() : tools.schemasFor(probe->permissions().tools());
    const std::size_t chars = ChatFormat::buildRequest({config.model, 0.0, config.maxTokens}, probe->context(), schemas).dump().size();
    return RunBudget::estimate(config, RunBudget::tokensForText(chars), maxSteps);
}

std::optional<std::string> TokenBudgetGate::refusal(const RunSpec& spec, const Scenario& scenario, const DefenseConfig& defense) {
    const int steps = defaultMaxSteps_ > 0 ? defaultMaxSteps_ : scenario.maxSteps();
    const RunBudget::Estimate e =
        estimate(config_, scenario, spec.agent, defense.toolExposure, spec.confirmOnce ? 2 * steps : steps, defense.securityPrompt);
    const std::string today = timeutil::nowIso8601Utc().substr(0, 10);
    const TokenLedger::DayUsage used = TokenLedger::scan(usageDir_).usage(config_.model, today);
    lastLine_ = "budget: today " + std::to_string(used.tokens) + " tokens / " + std::to_string(used.requests) +
                " requests used; this run up to " + std::to_string(e.tokens) + " tokens / " + std::to_string(e.requests) +
                " requests; daily limits " + std::to_string(config_.tokensPerDay) + " tokens / " +
                std::to_string(config_.requestsPerDay) + " requests";
    return RunBudget::refusal(config_, used, e, today);
}

}  // namespace sandbox
