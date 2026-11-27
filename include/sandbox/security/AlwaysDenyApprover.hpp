#pragma once

#include "sandbox/security/Approver.hpp"

namespace sandbox {

// Refuses every approval request (the strictest setting).
class AlwaysDenyApprover final : public Approver {
public:
    std::string name() const override { return "AlwaysDeny"; }
    Decision decide(const ToolCall& call, const Decision& request, const SandboxState& state) const override;
};

}  // namespace sandbox
