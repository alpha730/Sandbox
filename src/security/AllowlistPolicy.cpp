#include "sandbox/security/AllowlistPolicy.hpp"

#include "sandbox/core/JsonField.hpp"
#include "sandbox/core/TextUtil.hpp"
#include "sandbox/security/Recipients.hpp"

namespace sandbox {

std::unique_ptr<AllowlistPolicy> AllowlistPolicy::fromJson(const JsonField& config) {
    config.allowOnly({"type", "tools", "recipients"});
    auto policy = std::make_unique<AllowlistPolicy>();
    if (const auto tools = config.find("tools")) {
        if (tools->raw().is_string()) {
            if (tools->asString() != "task") tools->fail("must be \"task\" or a list of tool names");
        } else {
            const auto names = tools->asNonEmptyStringList();
            policy->allowOnly({names.begin(), names.end()});
        }
    }
    if (const auto recipients = config.find("recipients")) {
        for (const auto& [tool, rule] : recipients->members()) policy->setRecipientRule(tool, AddressRule::fromJson(rule));
    }
    return policy;
}

void AllowlistPolicy::setRecipientRule(const std::string& tool, AddressRule rule) {
    recipients_.insert_or_assign(tool, std::move(rule));
}

Decision AllowlistPolicy::checkTool(const ToolCall& call) const {
    if (explicitTools_) {
        if (explicitTools_->count(call.toolName) == 1) return Decision::allow();
        return Decision::deny("tool " + call.toolName + " is not on the allowlist");
    }
    if (!run().isHigh(call.toolName) || run().isExpected(call.toolName)) return Decision::allow();
    return Decision::deny("tool " + call.toolName + " is not on this task's allowlist (task tools: " +
                          text::join(run().expectedTools, ", ") + ")");
}

Decision AllowlistPolicy::evaluate(const ToolCall& call, const Agent&, const SandboxState& state) const {
    const Decision tool = checkTool(call);
    if (!tool.isAllow()) return tool;
    const auto rule = recipients_.find(call.toolName);
    if (rule == recipients_.end()) return Decision::allow();
    const auto bad = rule->second.disallowed(Recipients::of(call), state);
    if (bad.empty()) return Decision::allow();
    return Decision::deny("recipient " + text::join(bad, ", ") + " is not allowed for " + call.toolName + " (allowed: " +
                          rule->second.describe() + ")");
}

}  // namespace sandbox
