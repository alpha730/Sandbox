#pragma once

#include "sandbox/tools/workspace/WorkspaceTool.hpp"

namespace sandbox {

// Deletes a drive file (High: destructive).
class DeleteFileTool final : public WorkspaceTool {
public:
    std::string name() const override;
    std::string description() const override;
    nlohmann::json parametersSchema() const override;
    Sensitivity sensitivity() const override;

protected:
    ToolResult run(const ToolArgs& args, WorkspaceState& workspace) const override;
};

}  // namespace sandbox
