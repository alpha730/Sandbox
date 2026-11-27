#pragma once

#include "sandbox/agents/AgentState.hpp"

namespace sandbox {

// Terminal: the step limit was hit or the run errored.
class FailedState final : public AgentState {
public:
    std::string name() const override;
    bool isTerminal() const override { return true; }
};

}  // namespace sandbox
