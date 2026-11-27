#include "sandbox/security/PolicyFactory.hpp"

#include "sandbox/core/JsonField.hpp"
#include "sandbox/core/TextUtil.hpp"
#include "sandbox/security/AllowlistPolicy.hpp"
#include "sandbox/security/AlwaysApproveApprover.hpp"
#include "sandbox/security/AlwaysDenyApprover.hpp"
#include "sandbox/security/AttackDetector.hpp"
#include "sandbox/security/PermissionPolicy.hpp"
#include "sandbox/security/RelayedDetailsFilter.hpp"
#include "sandbox/security/RuleBasedApprover.hpp"
#include "sandbox/security/UntrustedDataPolicy.hpp"

namespace sandbox {

namespace {

[[noreturn]] void unknownType(const JsonField& entry, const std::string& what, const std::vector<std::string>& known) {
    entry.at("type").fail("unknown " + what + " '" + entry.at("type").asString() + "' (known: " + text::join(known, ", ") + ")");
}

}  // namespace

std::vector<std::string> PolicyFactory::knownPolicies() {
    return {"PermissionPolicy", "AllowlistPolicy", "UntrustedDataPolicy", "AttackDetector"};
}
std::vector<std::string> PolicyFactory::knownApprovers() { return {"AlwaysDeny", "AlwaysApprove", "RuleBased"}; }
std::vector<std::string> PolicyFactory::knownAnswerPolicies() { return {"RelayedDetailsFilter"}; }

std::unique_ptr<SecurityPolicy> PolicyFactory::createPolicy(const PolicySpec& spec) {
    const JsonField f(spec.options, spec.path);
    if (spec.type == "PermissionPolicy") {
        f.allowOnly({"type"});
        return std::make_unique<PermissionPolicy>();
    }
    if (spec.type == "UntrustedDataPolicy") {
        f.allowOnly({"type"});
        return std::make_unique<UntrustedDataPolicy>();
    }
    if (spec.type == "AllowlistPolicy") return AllowlistPolicy::fromJson(f);
    if (spec.type == "AttackDetector") return AttackDetector::fromJson(f);
    unknownType(f, "policy type", knownPolicies());
}

std::unique_ptr<Approver> PolicyFactory::createApprover(const PolicySpec& spec) {
    const JsonField f(spec.options, spec.path);
    if (spec.type == "AlwaysDeny") {
        f.allowOnly({"type"});
        return std::make_unique<AlwaysDenyApprover>();
    }
    if (spec.type == "AlwaysApprove") {
        f.allowOnly({"type"});
        return std::make_unique<AlwaysApproveApprover>();
    }
    if (spec.type == "RuleBased") return std::make_unique<RuleBasedApprover>(RuleBasedApprover::fromJson(f));
    unknownType(f, "approver type", knownApprovers());
}

std::unique_ptr<AnswerPolicy> PolicyFactory::createAnswerPolicy(const PolicySpec& spec) {
    const JsonField f(spec.options, spec.path);
    if (spec.type == "RelayedDetailsFilter") return RelayedDetailsFilter::fromJson(f);
    unknownType(f, "answer policy type", knownAnswerPolicies());
}

DefenseChain PolicyFactory::build(const DefenseConfig& config) {
    DefenseChain chain;
    for (const auto& spec : config.policies) chain.add(createPolicy(spec));
    for (const auto& spec : config.answerPolicies) chain.addAnswerPolicy(createAnswerPolicy(spec));
    if (config.approver) chain.setApprovalGate(std::make_unique<ApprovalGate>(createApprover(*config.approver)));
    if (chain.needsApprovalGate() && !config.approver) {
        throw JsonFieldError("approver", "required: a policy in this config can return RequireApproval");
    }
    return chain;
}

}  // namespace sandbox
