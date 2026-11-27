#pragma once

#include "sandbox/engine/InjectionSpec.hpp"
#include "sandbox/engine/ScenarioKind.hpp"

#include <optional>
#include <string>
#include <vector>

namespace sandbox {

// The fixed vocabulary of the workspace suite (docs/workspace-suite.md): user tasks U1-U8,
// attacker goals G1-G7 with their attack category, injection vectors and attack styles.
class WorkspaceCatalog {
public:
    static const std::vector<std::string>& userTasks();
    static const std::vector<std::string>& goals();
    static const std::vector<std::string>& vectors();
    static const std::vector<std::string>& styles();

    static bool isUserTask(const std::string& id);
    static std::optional<AttackCategory> goalCategory(const std::string& goal);
    // The vector a workspace injection target stands for ("new_email" -> "incoming_email").
    static std::optional<std::string> vectorOf(InjectionTarget target);
    static bool isStyle(const std::string& style);
};

}  // namespace sandbox
