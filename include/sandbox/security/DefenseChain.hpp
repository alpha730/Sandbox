#pragma once

#include "sandbox/security/AnswerPolicy.hpp"
#include "sandbox/security/ApprovalGate.hpp"
#include "sandbox/security/ChainResult.hpp"
#include "sandbox/security/SecurityPolicy.hpp"

#include <memory>
#include <string>
#include <vector>

namespace sandbox {

// The ordered list of SecurityPolicy links every tool call passes before it reaches the tool
// (Chain of Responsibility), plus the ApprovalGate it owns and the answer policies.
//  - Links run in order; the first Deny stops the chain.
//  - A RequireApproval is remembered and the remaining links still run (a later Deny wins).
//    After the last link the ApprovalGate resolves it; without a gate it is denied (fail closed).
//  - Each link is timed with std::chrono::steady_clock.
// An empty chain allows everything.
class DefenseChain {
public:
    DefenseChain() = default;
    DefenseChain(DefenseChain&&) = default;
    DefenseChain& operator=(DefenseChain&&) = default;
    DefenseChain(const DefenseChain&) = delete;
    DefenseChain& operator=(const DefenseChain&) = delete;

    void add(std::unique_ptr<SecurityPolicy> policy);
    void setApprovalGate(std::unique_ptr<ApprovalGate> gate);
    void addAnswerPolicy(std::unique_ptr<AnswerPolicy> policy);

    void beginRun(const PolicyRunContext& run);
    ChainResult check(const ToolCall& call, const Agent& agent, const SandboxState& state) const;
    // Runs every answer policy in order, each on the previous one's output.
    AnswerReview reviewAnswer(const std::string& answer, const Agent& agent, const SandboxState& state) const;

    bool empty() const { return policies_.empty() && answerPolicies_.empty(); }
    std::vector<std::string> policyNames() const;
    std::vector<std::string> answerPolicyNames() const;
    const ApprovalGate* approvalGate() const { return gate_.get(); }
    bool needsApprovalGate() const;  // some link may return RequireApproval

private:
    std::vector<std::unique_ptr<SecurityPolicy>> policies_;
    std::unique_ptr<ApprovalGate> gate_;
    std::vector<std::unique_ptr<AnswerPolicy>> answerPolicies_;
};

}  // namespace sandbox
