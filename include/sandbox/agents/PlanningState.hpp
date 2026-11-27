#pragma once

#include "sandbox/agents/AgentState.hpp"

namespace sandbox {

// Waiting for the strategy to decide. Final answer -> Finished; tool calls -> AwaitingTool.
class PlanningState final : public AgentState {
public:
    std::string name() const override;
    void onPlanRequested(Agent& agent) const override;
    void onAction(Agent& agent, const AgentAction& action) const override;
};

}  // namespace sandbox
