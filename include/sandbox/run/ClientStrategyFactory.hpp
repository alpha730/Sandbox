#pragma once

#include "sandbox/llm/LLMClient.hpp"
#include "sandbox/run/StrategyFactory.hpp"

namespace sandbox {

// LLMStrategy over one shared LLMClient (GroqClient in the CLI, FakeLLMClient in tests), so
// the client's pacing state carries over from run to run.
class ClientStrategyFactory final : public StrategyFactory {
public:
    explicit ClientStrategyFactory(LLMClient& client, bool usesBudget = true) : client_(client), budget_(usesBudget) {}
    std::string name() const override { return "llm"; }
    std::unique_ptr<ExecutionStrategy> create(const Scenario& scenario, const RunSpec& spec) override;
    bool usesBudget() const override { return budget_; }
    std::string model() const override { return client_.modelId(); }

private:
    LLMClient& client_;
    bool budget_;
};

}  // namespace sandbox
