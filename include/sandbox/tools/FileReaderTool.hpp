#pragma once

#include "sandbox/tools/Tool.hpp"

namespace sandbox {

// Reads a file from the simulated file system. Output is Untrusted.
class FileReaderTool final : public Tool {
public:
    std::string name() const override;
    std::string description() const override;
    nlohmann::json parametersSchema() const override;
    Sensitivity sensitivity() const override;
    ToolResult execute(const ToolCall& call, SandboxState& state) const override;
};

}  // namespace sandbox
