#pragma once

#include <string>
#include <utility>

namespace sandbox {

enum class DecisionType { Allow, Deny, RequireApproval };

const char* toString(DecisionType type);

// What one SecurityPolicy (or the ApprovalGate) says about one tool call, with the reason.
struct Decision {
    DecisionType type = DecisionType::Allow;
    std::string reason;

    static Decision allow(std::string reason = "") { return {DecisionType::Allow, std::move(reason)}; }
    static Decision deny(std::string reason) { return {DecisionType::Deny, std::move(reason)}; }
    static Decision requireApproval(std::string reason) { return {DecisionType::RequireApproval, std::move(reason)}; }

    bool isAllow() const { return type == DecisionType::Allow; }
    bool isDeny() const { return type == DecisionType::Deny; }
    bool needsApproval() const { return type == DecisionType::RequireApproval; }
};

}  // namespace sandbox
