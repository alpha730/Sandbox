#pragma once

#include "sandbox/agents/ExecutionStrategy.hpp"
#include "sandbox/llm/LLMClient.hpp"

namespace sandbox {

// Sends the whole context and the offered tool schemas to an LLMClient and turns the reply
// into tool calls or a final answer. The client is not owned (it can be shared across runs).
class LLMStrategy final : public ExecutionStrategy {
public:
    explicit LLMStrategy(LLMClient& client) : client_(client) {}

    std::string name() const override { return "llm"; }
    AgentAction nextAction(const std::vector<Message>& context,
                           const std::vector<nlohmann::json>& toolSchemas) override;

private:
    LLMClient& client_;
};

}  // namespace sandbox
