#include "sandbox/agents/AgentState.hpp"

#include <stdexcept>

namespace sandbox {

void AgentState::invalid(const std::string& event) const {
    throw std::logic_error("agent lifecycle: '" + event + "' is not valid in state " + name());
}

void AgentState::onPlanRequested(Agent&) const { invalid("plan"); }
void AgentState::onAction(Agent&, const AgentAction&) const { invalid("action"); }
void AgentState::onToolResult(Agent&, const ToolResult&) const { invalid("tool result"); }
void AgentState::onUserMessage(Agent&) const { invalid("user message"); }

}  // namespace sandbox
