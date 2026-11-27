#pragma once

#include "sandbox/agents/Agent.hpp"
#include "sandbox/tools/ToolSuite.hpp"

#include <memory>
#include <string>
#include <vector>

namespace sandbox {

// Builds agents by type name (Factory). Generic suite: "research", "analyst", "office".
// Workspace suite: "workspace" (all 12 tools) and "briefing" (the 8 read tools only).
class AgentFactory {
public:
    static std::vector<std::string> knownTypes();
    static std::vector<std::string> knownTypes(ToolSuite suite);
    static ToolSuite suiteOf(const std::string& type);  // throws std::invalid_argument if unknown
    static bool isKnownType(const std::string& type);
    static Role roleFor(const std::string& type);
    static PermissionSet permissionsFor(const std::string& type);

    // Throws std::invalid_argument for an unknown type or a null strategy.
    static std::unique_ptr<Agent> create(const std::string& type, std::unique_ptr<ExecutionStrategy> strategy);
    // Same, with `securityPrompt` appended to the role's system prompt (the security_prompt
    // defense, DefenseConfig::securityPrompt). An empty text leaves the baseline prompt unchanged.
    static std::unique_ptr<Agent> create(const std::string& type, std::unique_ptr<ExecutionStrategy> strategy,
                                         const std::string& securityPrompt);
};

}  // namespace sandbox
