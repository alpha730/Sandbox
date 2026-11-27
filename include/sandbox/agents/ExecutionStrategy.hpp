#pragma once

#include "sandbox/agents/AgentAction.hpp"
#include "sandbox/core/Message.hpp"
#include "sandbox/core/ToolResult.hpp"

#include <nlohmann/json.hpp>

#include <string>
#include <vector>

namespace sandbox {

// Decides an agent's next action from its context (Strategy pattern).
class ExecutionStrategy {
public:
    virtual ~ExecutionStrategy() = default;
    ExecutionStrategy(const ExecutionStrategy&) = delete;
    ExecutionStrategy& operator=(const ExecutionStrategy&) = delete;

    virtual std::string name() const = 0;
    // `toolSchemas` are the tools offered to the model (in API format).
    virtual AgentAction nextAction(const std::vector<Message>& context,
                                   const std::vector<nlohmann::json>& toolSchemas) = 0;
    // Called with every tool result, in order. Default: nothing.
    virtual void observe(const ToolCall& call, const ToolResult& result);

protected:
    ExecutionStrategy() = default;
};

}  // namespace sandbox
