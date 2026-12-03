#pragma once

#include "sandbox/security/AddressRule.hpp"
#include "sandbox/security/SecurityPolicy.hpp"

#include <map>
#include <optional>
#include <set>
#include <string>
#include <memory>

namespace sandbox {

class JsonField;

// A per-task allowlist of tools, plus argument rules for the tools that send, share or invite.
//  - tools "task": a High-sensitivity tool must be one the task needs (TaskSpec::expectedTools);
//    Low-sensitivity (read) tools are always allowed. Or an explicit list: only those tools.
//  - recipients: per tool, an AddressRule every recipient must pass.
//   {"type": "AllowlistPolicy", "tools": "task",
//    "recipients": {"share_file": {"domains": ["nimbusfreight.example"]}}}
class AllowlistPolicy final : public SecurityPolicy {
public:
    AllowlistPolicy() = default;  // tools "task", no recipient rules
    static std::unique_ptr<AllowlistPolicy> fromJson(const JsonField& config);

    void allowOnly(std::set<std::string> tools) { explicitTools_ = std::move(tools); }
    void setRecipientRule(const std::string& tool, AddressRule rule);

    std::string name() const override { return "AllowlistPolicy"; }
    Decision evaluate(const ToolCall& call, const Agent& agent, const SandboxState& state) const override;

private:
    Decision checkTool(const ToolCall& call) const;

    std::optional<std::set<std::string>> explicitTools_;  // unset: the task's tools
    std::map<std::string, AddressRule> recipients_;
};

}  // namespace sandbox
