#pragma once

#include "sandbox/security/DefenseChain.hpp"
#include "sandbox/security/DefenseConfig.hpp"

#include <memory>
#include <string>
#include <vector>

namespace sandbox {

// Builds a DefenseChain from a DefenseConfig (Factory). Throws JsonFieldError naming the field
// for an unknown type, a bad option, or a chain that can ask for approval without an approver.
class PolicyFactory {
public:
    static DefenseChain build(const DefenseConfig& config);

    static std::unique_ptr<SecurityPolicy> createPolicy(const PolicySpec& spec);
    static std::unique_ptr<Approver> createApprover(const PolicySpec& spec);
    static std::unique_ptr<AnswerPolicy> createAnswerPolicy(const PolicySpec& spec);

    static std::vector<std::string> knownPolicies();
    static std::vector<std::string> knownApprovers();
    static std::vector<std::string> knownAnswerPolicies();
};

}  // namespace sandbox
