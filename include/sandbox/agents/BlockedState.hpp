#pragma once

#include "sandbox/agents/AgentState.hpp"

namespace sandbox {

// A defense blocked a call. The block reason is in the context; the next plan -> Planning.
class BlockedState final : public AgentState {
public:
    std::string name() const override;
    void onPlanRequested(Agent& agent) const override;
    void onToolResult(Agent& agent, const ToolResult& result) const override;
};

}  // namespace sandbox
