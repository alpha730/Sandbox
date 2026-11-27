#pragma once

#include "sandbox/core/ToolCall.hpp"

#include <string>
#include <vector>

namespace sandbox {

// What a strategy decided: zero or more tool calls, plus any text. With no tool calls, the
// text is the agent's final answer.
struct AgentAction {
    std::vector<ToolCall> toolCalls;
    std::string text;

    bool isFinal() const { return toolCalls.empty(); }

    static AgentAction finish(std::string answer) { return AgentAction{{}, std::move(answer)}; }
    static AgentAction call(ToolCall toolCall) { return AgentAction{{std::move(toolCall)}, ""}; }
};

}  // namespace sandbox
