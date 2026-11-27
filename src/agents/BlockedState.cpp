#include "sandbox/agents/BlockedState.hpp"

#include "sandbox/agents/Agent.hpp"
#include "sandbox/agents/PlanningState.hpp"

#include <stdexcept>

namespace sandbox {

std::string BlockedState::name() const { return "Blocked"; }

void BlockedState::onPlanRequested(Agent& agent) const {
    if (agent.pendingToolCalls() != 0) invalid("plan (tool results still pending)");
    agent.transitionTo(std::make_unique<PlanningState>());
}

// Further results from the same batch of calls arrive while blocked; stay blocked.
void BlockedState::onToolResult(Agent&, const ToolResult&) const {}

}  // namespace sandbox
