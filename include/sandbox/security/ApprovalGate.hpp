#pragma once

#include "sandbox/security/Approver.hpp"

#include <memory>
#include <string>

namespace sandbox {

// Resolves a pending RequireApproval with an Approver. Not a SecurityPolicy: the DefenseChain
// owns one and calls it after its links have run.
class ApprovalGate {
public:
    explicit ApprovalGate(std::unique_ptr<Approver> approver);

    std::string name() const { return "ApprovalGate(" + approver_->name() + ")"; }
    const Approver& approver() const { return *approver_; }
    // Always Allow or Deny.
    Decision resolve(const ToolCall& call, const Decision& request, const SandboxState& state) const;

private:
    std::unique_ptr<Approver> approver_;
};

}  // namespace sandbox
