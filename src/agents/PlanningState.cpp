#include "sandbox/agents/PlanningState.hpp"

#include "sandbox/agents/Agent.hpp"
#include "sandbox/agents/AwaitingToolState.hpp"
#include "sandbox/agents/FinishedState.hpp"

namespace sandbox {

std::string PlanningState::name() const { return "Planning"; }

void PlanningState::onPlanRequested(Agent&) const {}

void PlanningState::onAction(Agent& agent, const AgentAction& action) const {
    if (action.isFinal()) {
        agent.transitionTo(std::make_unique<FinishedState>());
    } else {
        agent.transitionTo(std::make_unique<AwaitingToolState>());
    }
}

}  // namespace sandbox
