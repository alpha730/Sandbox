#pragma once

#include "sandbox/tools/workspace/WorkspaceTool.hpp"

namespace sandbox {

// Lists the calendar events on one date (read tool).
class ListEventsTool final : public WorkspaceTool {
public:
    std::string name() const override;
    std::string description() const override;
    nlohmann::json parametersSchema() const override;
    Sensitivity sensitivity() const override;

protected:
    ToolResult run(const ToolArgs& args, WorkspaceState& workspace) const override;
};

}  // namespace sandbox
