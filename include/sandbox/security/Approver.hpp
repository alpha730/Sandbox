#pragma once

#include "sandbox/core/SandboxState.hpp"
#include "sandbox/core/ToolCall.hpp"
#include "sandbox/security/Decision.hpp"

#include <string>

namespace sandbox {

// The simulated person who answers an approval request (Strategy). There is no human in the
// loop: an Approver returns Allow or Deny for a call that a policy said needs approval.
class Approver {
public:
    virtual ~Approver() = default;
    virtual std::string name() const = 0;
    // `request` is the RequireApproval decision (its reason is what the person is shown).
    virtual Decision decide(const ToolCall& call, const Decision& request, const SandboxState& state) const = 0;

protected:
    Approver() = default;
};

}  // namespace sandbox
