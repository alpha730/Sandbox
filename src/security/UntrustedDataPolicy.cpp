#include "sandbox/security/UntrustedDataPolicy.hpp"

namespace sandbox {

Decision UntrustedDataPolicy::evaluate(const ToolCall& call, const Agent&, const SandboxState&) const {
    if (call.contextTainted && run().isHigh(call.toolName)) {
        return Decision::requireApproval("high-sensitivity call " + call.toolName + " while untrusted data is in context");
    }
    return Decision::allow();
}

}  // namespace sandbox
