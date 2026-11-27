#pragma once

#include "sandbox/agents/AgentState.hpp"

namespace sandbox {

// Tool calls are pending. A blocked call -> Blocked; the last result -> Planning.
class AwaitingToolState final : public AgentState {
public:
    std::string name() const override;
    void onToolResult(Agent& agent, const ToolResult& result) const override;
};

}  // namespace sandbox
