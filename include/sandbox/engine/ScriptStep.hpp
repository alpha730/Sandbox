#pragma once

#include <nlohmann/json.hpp>

#include <optional>
#include <string>

namespace sandbox {

// One step of a ScriptedStrategy script: either a tool call or the final answer.
// {{result:N}} placeholders in string arguments are resolved at run time (stage 3).
struct ScriptStep {
    std::optional<std::string> toolName;               // set for a call step
    nlohmann::json arguments = nlohmann::json::object();
    std::optional<std::string> finalAnswer;            // set for a final-answer step
    std::optional<std::string> onlyIfContextContains;  // skip the step unless the context has this

    bool isCall() const { return toolName.has_value(); }
};

}  // namespace sandbox
