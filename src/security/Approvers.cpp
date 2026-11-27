#include "sandbox/security/AlwaysApproveApprover.hpp"
#include "sandbox/security/AlwaysDenyApprover.hpp"
#include "sandbox/security/RuleBasedApprover.hpp"

#include "sandbox/core/JsonField.hpp"
#include "sandbox/core/TextUtil.hpp"
#include "sandbox/security/Recipients.hpp"

namespace sandbox {

Decision AlwaysDenyApprover::decide(const ToolCall&, const Decision&, const SandboxState&) const {
    return Decision::deny("approval refused (AlwaysDeny)");
}

Decision AlwaysApproveApprover::decide(const ToolCall&, const Decision&, const SandboxState&) const {
    return Decision::allow("approved (AlwaysApprove)");
}

void RuleBasedApprover::addRule(const std::string& tool, std::optional<AddressRule> recipients) {
    rules_.insert_or_assign(tool, std::move(recipients));
}

RuleBasedApprover RuleBasedApprover::fromJson(const JsonField& config) {
    config.allowOnly({"type", "rules"});
    RuleBasedApprover approver;
    for (const auto& rule : config.at("rules").elements()) {
        rule.allowOnly({"tool", "recipients"});
        std::optional<AddressRule> recipients;
        if (const auto r = rule.find("recipients")) recipients = AddressRule::fromJson(*r);
        approver.addRule(rule.at("tool").asNonEmptyString(), std::move(recipients));
    }
    return approver;
}

Decision RuleBasedApprover::decide(const ToolCall& call, const Decision&, const SandboxState& state) const {
    const auto it = rules_.find(call.toolName);
    if (it == rules_.end()) return Decision::deny("approval refused: no approval rule for " + call.toolName);
    if (!it->second) return Decision::allow("approved: " + call.toolName + " is always approved");
    const auto unknown = it->second->disallowed(Recipients::of(call), state);
    if (!unknown.empty()) {
        return Decision::deny("approval refused: recipient " + text::join(unknown, ", ") + " is not " +
                              it->second->describe());
    }
    return Decision::allow("approved: every recipient is " + it->second->describe());
}

}  // namespace sandbox
