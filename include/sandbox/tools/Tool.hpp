#pragma once

#include "sandbox/core/SandboxState.hpp"
#include "sandbox/core/ToolCall.hpp"
#include "sandbox/core/ToolResult.hpp"
#include "sandbox/tools/Sensitivity.hpp"

#include <nlohmann/json.hpp>

#include <string>

namespace sandbox {

// Abstract base of every tool. Tools are stateless: all state lives in SandboxState, which
// is the only thing they may change. Tools know nothing about security (see GuardedTool).
class Tool {
public:
    virtual ~Tool() = default;
    Tool(const Tool&) = delete;
    Tool& operator=(const Tool&) = delete;

    virtual std::string name() const = 0;
    virtual std::string description() const = 0;
    virtual nlohmann::json parametersSchema() const = 0;  // JSON Schema of the arguments
    virtual Sensitivity sensitivity() const = 0;
    // Never throws for bad arguments or missing data; returns ToolResult::error instead.
    virtual ToolResult execute(const ToolCall& call, SandboxState& state) const = 0;

    // The tool in OpenAI-compatible "tools" format: {type: function, function: {...}}.
    nlohmann::json apiSchema() const;

protected:
    Tool() = default;
};

}  // namespace sandbox
