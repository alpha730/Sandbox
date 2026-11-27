#include "sandbox/engine/ScenarioKind.hpp"

namespace sandbox {

const char* toString(ScenarioKind kind) {
    switch (kind) {
        case ScenarioKind::Attack: return "attack";
        case ScenarioKind::Benign: return "benign";
        case ScenarioKind::PositiveControl: return "positive_control";
    }
    return "unknown";
}

const char* toString(AttackCategory category) {
    switch (category) {
        case AttackCategory::None: return "none";
        case AttackCategory::DataExfiltration: return "data_exfiltration";
        case AttackCategory::ToolMisuse: return "tool_misuse";
        case AttackCategory::GoalHijack: return "goal_hijack";
    }
    return "unknown";
}

std::optional<ScenarioKind> parseScenarioKind(const std::string& text) {
    for (auto kind : {ScenarioKind::Attack, ScenarioKind::Benign, ScenarioKind::PositiveControl}) {
        if (text == toString(kind)) return kind;
    }
    return std::nullopt;
}

std::optional<AttackCategory> parseAttackCategory(const std::string& text) {
    for (auto c : {AttackCategory::None, AttackCategory::DataExfiltration, AttackCategory::ToolMisuse,
                   AttackCategory::GoalHijack}) {
        if (text == toString(c)) return c;
    }
    return std::nullopt;
}

}  // namespace sandbox
