#pragma once

#include "sandbox/tools/Tool.hpp"
#include "sandbox/tools/ToolArgs.hpp"
#include "sandbox/workspace/WorkspaceState.hpp"

namespace sandbox {

// Base of the workspace-suite tools (Template Method): execute() checks that the sandbox has
// a workspace, reads the arguments and turns InvalidToolArguments into ToolResult::error, so
// subclasses only implement run(). Read tools return Untrusted output (the content comes from
// other people); write tools return a Trusted confirmation written by the harness.
class WorkspaceTool : public Tool {
public:
    ToolResult execute(const ToolCall& call, SandboxState& state) const final;

protected:
    virtual ToolResult run(const ToolArgs& args, WorkspaceState& workspace) const = 0;

    // Helpers for subclasses.
    static ToolResult untrustedJson(const nlohmann::json& value, const std::string& source);
    static std::string requireDate(const ToolArgs& args, const std::string& key);
    static std::string requireDateTime(const ToolArgs& args, const std::string& key);
    static nlohmann::json objectSchema(nlohmann::json properties, std::vector<std::string> required);
};

}  // namespace sandbox
