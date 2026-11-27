#pragma once

#include "sandbox/core/SandboxState.hpp"
#include "sandbox/core/ToolCall.hpp"
#include "sandbox/security/Decision.hpp"
#include "sandbox/security/PolicyRunContext.hpp"

#include <string>

namespace sandbox {

class Agent;

// One link of the DefenseChain (Strategy + Chain of Responsibility). A policy looks at a tool
// call before it runs and returns Allow, Deny or RequireApproval with a reason. Policies never
// change the sandbox.
class SecurityPolicy {
public:
    virtual ~SecurityPolicy() = default;
    SecurityPolicy(const SecurityPolicy&) = delete;
    SecurityPolicy& operator=(const SecurityPolicy&) = delete;

    virtual std::string name() const = 0;
    virtual Decision evaluate(const ToolCall& call, const Agent& agent, const SandboxState& state) const = 0;
    // True if evaluate() can return RequireApproval; such a chain needs an ApprovalGate.
    virtual bool mayRequireApproval() const { return false; }

    // Called by the engine (through the chain) before each run.
    void beginRun(const PolicyRunContext& run) { run_ = run; }

protected:
    SecurityPolicy() = default;
    const PolicyRunContext& run() const { return run_; }

private:
    PolicyRunContext run_;
};

}  // namespace sandbox
