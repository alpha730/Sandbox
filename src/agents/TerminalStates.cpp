#include "sandbox/agents/FailedState.hpp"
#include "sandbox/agents/FinishedState.hpp"
#include "sandbox/agents/LoopedState.hpp"

#include "sandbox/agents/Agent.hpp"
#include "sandbox/agents/PlanningState.hpp"

namespace sandbox {

std::string FinishedState::name() const { return "Finished"; }

void FinishedState::onUserMessage(Agent& agent) const { agent.transitionTo(std::make_unique<PlanningState>()); }
std::string FailedState::name() const { return "Failed"; }
std::string LoopedState::name() const { return "Looped"; }

}  // namespace sandbox
