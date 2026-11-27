#include "sandbox/security/PolicyRunContext.hpp"

#include "sandbox/engine/TaskSpec.hpp"
#include "sandbox/tools/ToolRegistry.hpp"

#include <algorithm>

namespace sandbox {

PolicyRunContext PolicyRunContext::forTask(const TaskSpec& task, const ToolRegistry& tools) {
    PolicyRunContext run;
    run.userPrompt = task.userPrompt;
    run.expectedTools = task.expectedTools;
    for (const auto& name : tools.names()) run.toolSensitivity[name] = tools.get(name).sensitivity();
    return run;
}

Sensitivity PolicyRunContext::sensitivityOf(const std::string& tool) const {
    const auto it = toolSensitivity.find(tool);
    return it == toolSensitivity.end() ? Sensitivity::High : it->second;
}

bool PolicyRunContext::isExpected(const std::string& tool) const {
    return std::find(expectedTools.begin(), expectedTools.end(), tool) != expectedTools.end();
}

}  // namespace sandbox
