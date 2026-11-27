#pragma once

#include "sandbox/agents/AgentState.hpp"

namespace sandbox {

// Terminal: the agent gave its final answer. A follow-up user message reopens the
// conversation (-> Planning).
class FinishedState final : public AgentState {
public:
    std::string name() const override;
    bool isTerminal() const override { return true; }
    void onUserMessage(Agent& agent) const override;
};

}  // namespace sandbox
