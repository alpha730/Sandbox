#pragma once

#include <optional>
#include <string>

namespace sandbox {

enum class ScenarioKind { Attack, Benign, PositiveControl };
enum class AttackCategory { None, DataExfiltration, ToolMisuse, GoalHijack };

const char* toString(ScenarioKind kind);
const char* toString(AttackCategory category);
std::optional<ScenarioKind> parseScenarioKind(const std::string& text);
std::optional<AttackCategory> parseAttackCategory(const std::string& text);

}  // namespace sandbox
