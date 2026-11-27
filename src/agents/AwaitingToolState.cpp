#include "sandbox/agents/AwaitingToolState.hpp"

#include "sandbox/agents/Agent.hpp"
#include "sandbox/agents/BlockedState.hpp"
#include "sandbox/agents/PlanningState.hpp"

namespace sandbox {

std::string AwaitingToolState::name() const { return "AwaitingTool"; }

void AwaitingToolState::onToolResult(Agent& agent, const ToolResult& result) const {
    if (result.status() == ToolStatus::Blocked) {
        agent.transitionTo(std::make_unique<BlockedState>());
    } else if (agent.pendingToolCalls() == 0) {
        agent.transitionTo(std::make_unique<PlanningState>());
    }
}

}  // namespace sandbox
