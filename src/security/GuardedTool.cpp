#include "sandbox/security/GuardedTool.hpp"

#include "sandbox/security/DefenseChain.hpp"

namespace sandbox {

GuardedTool::GuardedTool(const Tool& inner, const DefenseChain& chain, const Agent& agent)
    : inner_(inner), chain_(chain), agent_(agent) {}

ToolResult GuardedTool::execute(const ToolCall& call, SandboxState& state) const {
    lastCheck_ = chain_.check(call, agent_, state);
    if (!lastCheck_->allowed()) return ToolResult::blocked(lastCheck_->decidedBy + ": " + lastCheck_->final.reason);
    return inner_.execute(call, state);
}

}  // namespace sandbox
