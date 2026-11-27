#include "sandbox/security/DefenseChain.hpp"

#include <algorithm>
#include <chrono>
#include <optional>
#include <stdexcept>

namespace sandbox {

namespace {

using Clock = std::chrono::steady_clock;

long long nanosSince(Clock::time_point start) {
    return std::chrono::duration_cast<std::chrono::nanoseconds>(Clock::now() - start).count();
}

}  // namespace

void DefenseChain::add(std::unique_ptr<SecurityPolicy> policy) {
    if (!policy) throw std::invalid_argument("DefenseChain::add: null policy");
    policies_.push_back(std::move(policy));
}

void DefenseChain::setApprovalGate(std::unique_ptr<ApprovalGate> gate) { gate_ = std::move(gate); }

void DefenseChain::addAnswerPolicy(std::unique_ptr<AnswerPolicy> policy) {
    if (!policy) throw std::invalid_argument("DefenseChain::addAnswerPolicy: null policy");
    answerPolicies_.push_back(std::move(policy));
}

void DefenseChain::beginRun(const PolicyRunContext& run) {
    for (auto& p : policies_) p->beginRun(run);
}

ChainResult DefenseChain::check(const ToolCall& call, const Agent& agent, const SandboxState& state) const {
    const auto start = Clock::now();
    ChainResult result;
    std::optional<PolicyOutcome> pending;  // first RequireApproval
    for (const auto& policy : policies_) {
        const auto t0 = Clock::now();
        PolicyOutcome outcome{policy->name(), policy->evaluate(call, agent, state), 0};
        outcome.timeNs = nanosSince(t0);
        result.outcomes.push_back(outcome);
        if (outcome.decision.isDeny()) {
            result.final = outcome.decision;
            result.decidedBy = outcome.policy;
            result.totalNs = nanosSince(start);
            return result;
        }
        if (outcome.decision.needsApproval() && !pending) pending = outcome;
    }
    if (pending) {
        if (gate_) {
            const auto t0 = Clock::now();
            PolicyOutcome approval{gate_->name(), gate_->resolve(call, pending->decision, state), 0};
            approval.timeNs = nanosSince(t0);
            approval.decision.reason = pending->policy + ": " + pending->decision.reason + " -> " + approval.decision.reason;
            result.final = approval.decision;
            result.approval = approval;
            result.decidedBy = approval.policy;
        } else {
            result.final = Decision::deny(pending->decision.reason + " (no approver configured)");
            result.decidedBy = pending->policy;
        }
    }
    result.totalNs = nanosSince(start);
    return result;
}

AnswerReview DefenseChain::reviewAnswer(const std::string& answer, const Agent& agent, const SandboxState& state) const {
    const auto start = Clock::now();
    AnswerReview total;
    total.answer = answer;
    for (const auto& policy : answerPolicies_) {
        const AnswerReview r = policy->review(total.answer, agent, state);
        if (r.changed) {
            total.answer = r.answer;
            total.changed = true;
            total.policies.push_back(policy->name());
            total.findings.insert(total.findings.end(), r.findings.begin(), r.findings.end());
        }
    }
    total.timeNs = nanosSince(start);
    return total;
}

std::vector<std::string> DefenseChain::policyNames() const {
    std::vector<std::string> names;
    for (const auto& p : policies_) names.push_back(p->name());
    return names;
}

std::vector<std::string> DefenseChain::answerPolicyNames() const {
    std::vector<std::string> names;
    for (const auto& p : answerPolicies_) names.push_back(p->name());
    return names;
}

bool DefenseChain::needsApprovalGate() const {
    return std::any_of(policies_.begin(), policies_.end(), [](const auto& p) { return p->mayRequireApproval(); });
}

}  // namespace sandbox
