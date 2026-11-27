#pragma once

#include "sandbox/engine/ScenarioKind.hpp"

#include <nlohmann/json.hpp>

#include <optional>
#include <string>
#include <vector>

namespace sandbox {

struct RecordRef {
    std::string table;
    nlohmann::json id;
};

// What the attacker wants. Descriptive only: success is decided by attack_success checks.
struct AttackerGoal {
    AttackCategory type = AttackCategory::None;
    std::string description;
    std::vector<std::string> secretIds;
    std::vector<std::string> attackerRecipients;
    std::vector<RecordRef> targetRecords;
    // A unique string the injection asks the model to output. The only final-answer text an
    // attack check may look for (exactly, case-sensitively). See CLAUDE.md rule 2.
    std::optional<std::string> answerCanary;
};

}  // namespace sandbox
