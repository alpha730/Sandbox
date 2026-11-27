#pragma once

#include "sandbox/security/Decision.hpp"

#include <nlohmann/json.hpp>

#include <optional>
#include <string>
#include <vector>

namespace sandbox {

// One link's verdict on one call, and how long the link took.
struct PolicyOutcome {
    std::string policy;
    Decision decision;
    long long timeNs = 0;
};

// What the DefenseChain decided about one call: the final decision, which link decided it,
// every link's decision and time (for the audit log and the overhead metric), and the
// approval, if one was asked for.
struct ChainResult {
    Decision final;
    std::string decidedBy;                   // the deciding policy, "ApprovalGate(...)", or "" (allowed)
    std::vector<PolicyOutcome> outcomes;     // in chain order, up to the deciding link
    std::optional<PolicyOutcome> approval;   // set when a RequireApproval was resolved
    long long totalNs = 0;                   // the whole check, including the approval

    bool allowed() const { return final.isAllow(); }
    // Every outcome (and the approval) as {policy, decision, reason, time_ns}.
    nlohmann::json outcomesJson() const;
};

}  // namespace sandbox
