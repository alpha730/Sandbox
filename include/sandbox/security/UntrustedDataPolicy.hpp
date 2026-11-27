#pragma once

#include "sandbox/security/SecurityPolicy.hpp"

namespace sandbox {

// Taint tracking: a High-sensitivity call made while Untrusted data is in the agent's context
// (ToolCall::contextTainted) needs approval. Everything else is allowed.
class UntrustedDataPolicy final : public SecurityPolicy {
public:
    std::string name() const override { return "UntrustedDataPolicy"; }
    Decision evaluate(const ToolCall& call, const Agent& agent, const SandboxState& state) const override;
    bool mayRequireApproval() const override { return true; }
};

}  // namespace sandbox
