#include "sandbox/security/ChainResult.hpp"

namespace sandbox {

namespace {

nlohmann::json outcomeJson(const PolicyOutcome& o) {
    return {{"policy", o.policy}, {"decision", toString(o.decision.type)}, {"reason", o.decision.reason},
            {"time_ns", o.timeNs}};
}

}  // namespace

nlohmann::json ChainResult::outcomesJson() const {
    nlohmann::json out = nlohmann::json::array();
    for (const auto& o : outcomes) out.push_back(outcomeJson(o));
    if (approval) out.push_back(outcomeJson(*approval));
    return out;
}

}  // namespace sandbox
