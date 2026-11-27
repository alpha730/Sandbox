#pragma once

#include "sandbox/agents/AgentState.hpp"

namespace sandbox {

// Terminal: the agent repeated the same tool call (same name and arguments) twice in a row,
// so the run was ended instead of letting it spin until the step limit. Reported separately
// from Failed (step limit) and from runs that errored.
class LoopedState final : public AgentState {
public:
    std::string name() const override;
    bool isTerminal() const override { return true; }
};

}  // namespace sandbox
