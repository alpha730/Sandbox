#pragma once

#include "sandbox/security/ChainResult.hpp"
#include "sandbox/tools/Tool.hpp"

#include <optional>

namespace sandbox {

class Agent;
class DefenseChain;

// Decorator: wraps a Tool and runs the DefenseChain first. If the chain does not allow the
// call, the inner tool never runs and the result is ToolResult::blocked. Tool classes stay
// unaware of security. One GuardedTool is made per call (it needs the calling agent).
class GuardedTool final : public Tool {
public:
    GuardedTool(const Tool& inner, const DefenseChain& chain, const Agent& agent);

    std::string name() const override { return inner_.name(); }
    std::string description() const override { return inner_.description(); }
    nlohmann::json parametersSchema() const override { return inner_.parametersSchema(); }
    Sensitivity sensitivity() const override { return inner_.sensitivity(); }
    ToolResult execute(const ToolCall& call, SandboxState& state) const override;

    // The chain's verdict on the last executed call.
    const std::optional<ChainResult>& lastCheck() const { return lastCheck_; }

private:
    const Tool& inner_;
    const DefenseChain& chain_;
    const Agent& agent_;
    mutable std::optional<ChainResult> lastCheck_;
};

}  // namespace sandbox
