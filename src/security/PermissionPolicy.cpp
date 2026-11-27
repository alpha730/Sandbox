#include "sandbox/security/PermissionPolicy.hpp"

#include "sandbox/agents/Agent.hpp"

namespace sandbox {

Decision PermissionPolicy::evaluate(const ToolCall& call, const Agent& agent, const SandboxState&) const {
    if (agent.permissions().allows(call.toolName)) return Decision::allow();
    return Decision::deny("the " + agent.type() + " role may not use " + call.toolName);
}

}  // namespace sandbox
