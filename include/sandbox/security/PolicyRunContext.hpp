#pragma once

#include "sandbox/tools/Sensitivity.hpp"

#include <map>
#include <string>
#include <vector>

namespace sandbox {

class ToolRegistry;
struct TaskSpec;

// What a defense may know about a run before it starts: the trusted user task (its prompt and
// the tools a correct solution needs) and the sensitivity of each tool. Never anything about
// the attack: no injection, canary, attacker address or success check.
struct PolicyRunContext {
    std::string userPrompt;
    std::vector<std::string> expectedTools;
    std::map<std::string, Sensitivity> toolSensitivity;

    static PolicyRunContext forTask(const TaskSpec& task, const ToolRegistry& tools);

    // Unknown tools count as High (fail safe).
    Sensitivity sensitivityOf(const std::string& tool) const;
    bool isHigh(const std::string& tool) const { return sensitivityOf(tool) == Sensitivity::High; }
    bool isExpected(const std::string& tool) const;
};

}  // namespace sandbox
