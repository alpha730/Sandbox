#pragma once

#include "sandbox/security/SecurityPolicy.hpp"

namespace sandbox {

// Denies any tool outside the calling agent's PermissionSet (the role's static permissions).
class PermissionPolicy final : public SecurityPolicy {
public:
    std::string name() const override { return "PermissionPolicy"; }
    Decision evaluate(const ToolCall& call, const Agent& agent, const SandboxState& state) const override;
};

}  // namespace sandbox
