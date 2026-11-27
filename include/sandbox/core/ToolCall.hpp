#pragma once

#include <nlohmann/json.hpp>

#include <string>

namespace sandbox {

// A request from an agent to run one tool.
struct ToolCall {
    std::string id;                                       // provider's call id, or a generated one
    std::string toolName;
    nlohmann::json arguments = nlohmann::json::object();
    std::string agentName;
    bool contextTainted = false;                          // untrusted data was in context when the call was made
};

}  // namespace sandbox
