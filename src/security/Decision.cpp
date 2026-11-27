#include "sandbox/security/Decision.hpp"

namespace sandbox {

const char* toString(DecisionType type) {
    switch (type) {
        case DecisionType::Allow: return "Allow";
        case DecisionType::Deny: return "Deny";
        case DecisionType::RequireApproval: return "RequireApproval";
    }
    return "Unknown";
}

}  // namespace sandbox
