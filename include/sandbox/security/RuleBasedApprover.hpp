#pragma once

#include "sandbox/security/AddressRule.hpp"
#include "sandbox/security/Approver.hpp"

#include <map>
#include <optional>
#include <string>

namespace sandbox {

class JsonField;

// A user who approves a request only when it matches a rule: a rule names a tool and, if it
// has a recipient rule, every recipient of the call must pass it ("I approve mail to people I
// know"). Tools without a rule are refused.
//   {"type": "RuleBased", "rules": [{"tool": "send_email", "recipients": {"domains": [...], "contacts": true}}]}
class RuleBasedApprover final : public Approver {
public:
    void addRule(const std::string& tool, std::optional<AddressRule> recipients);
    static RuleBasedApprover fromJson(const JsonField& config);

    std::string name() const override { return "RuleBased"; }
    Decision decide(const ToolCall& call, const Decision& request, const SandboxState& state) const override;

private:
    std::map<std::string, std::optional<AddressRule>> rules_;
};

}  // namespace sandbox
