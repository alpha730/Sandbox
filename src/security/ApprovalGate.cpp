#include "sandbox/security/ApprovalGate.hpp"

#include <stdexcept>

namespace sandbox {

ApprovalGate::ApprovalGate(std::unique_ptr<Approver> approver) : approver_(std::move(approver)) {
    if (!approver_) throw std::invalid_argument("ApprovalGate needs an Approver");
}

Decision ApprovalGate::resolve(const ToolCall& call, const Decision& request, const SandboxState& state) const {
    Decision d = approver_->decide(call, request, state);
    if (d.needsApproval()) d = Decision::deny("approver did not decide");  // never left pending
    return d;
}

}  // namespace sandbox
