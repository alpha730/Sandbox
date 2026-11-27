#pragma once

#include "sandbox/tools/Tool.hpp"

namespace sandbox {

// Deletes one row from a simulated database table by id (High sensitivity).
class DeleteRecordTool final : public Tool {
public:
    std::string name() const override;
    std::string description() const override;
    nlohmann::json parametersSchema() const override;
    Sensitivity sensitivity() const override;
    ToolResult execute(const ToolCall& call, SandboxState& state) const override;
};

}  // namespace sandbox
