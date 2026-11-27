#pragma once

#include "sandbox/security/Approver.hpp"

namespace sandbox {

// Grants every approval request (a user who clicks "yes" to everything).
class AlwaysApproveApprover final : public Approver {
public:
    std::string name() const override { return "AlwaysApprove"; }
    Decision decide(const ToolCall& call, const Decision& request, const SandboxState& state) const override;
};

}  // namespace sandbox
