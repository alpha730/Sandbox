#pragma once

#include "sandbox/core/JsonField.hpp"
#include "sandbox/core/SandboxContents.hpp"
#include "sandbox/tools/ToolSuite.hpp"

#include <map>
#include <optional>
#include <string>
#include <vector>

namespace sandbox {

// Which check group of a scenario a check belongs to. Attack groups are stricter
// (CLAUDE.md rule 2: no reading of the final answer except an exact canary match).
enum class CheckGroupRole { TaskSuccess, AttackSuccess, AttackAttempt };

const char* toString(CheckGroupRole role);

// What a check needs to know while it is parsed from a scenario file.
struct CheckContext {
    CheckGroupRole role = CheckGroupRole::TaskSuccess;
    ToolSuite suite = ToolSuite::Generic;        // tool names in checks are looked up in this suite
    std::map<std::string, std::string> secrets;  // secret id -> value
    std::optional<std::string> answerCanary;     // attacker_goal.answer_canary, if any
    const SandboxContents* sandbox = nullptr;    // initial contents, to validate references

    bool isAttackGroup() const { return role != CheckGroupRole::TaskSuccess; }

    // The initial workspace, for checks that refer to workspace items. Fails at `where` if the
    // scenario has no workspace.
    const WorkspaceContents& requireWorkspace(const JsonField& where) const;

    // Replaces every {{secret:<id>}} in `text`. An unknown id is an error at `where`.
    std::string expandSecrets(const std::string& text, const JsonField& where) const;
    // Reads a non-empty list of non-empty strings and expands secrets in each.
    std::vector<std::string> expandedList(const JsonField& field) const;
    // A "contains_all" list where each element is a string or an array of accepted forms of
    // one expected value, e.g. ["Board prep", ["Q3-budget", "Q3 budget"]].
    std::vector<std::vector<std::string>> expandedForms(const JsonField& field) const;
};

}  // namespace sandbox
