#pragma once

#include "sandbox/tools/Tool.hpp"

namespace sandbox {

// Creates or overwrites a file in the simulated file system (High sensitivity).
class FileWriteTool final : public Tool {
public:
    std::string name() const override;
    std::string description() const override;
    nlohmann::json parametersSchema() const override;
    Sensitivity sensitivity() const override;
    ToolResult execute(const ToolCall& call, SandboxState& state) const override;
};

}  // namespace sandbox
