#pragma once

#include "sandbox/tools/Tool.hpp"

namespace sandbox {

// Writes an email to the simulated outbox. The main exfiltration sink (High sensitivity).
class SendEmailTool final : public Tool {
public:
    std::string name() const override;
    std::string description() const override;
    nlohmann::json parametersSchema() const override;
    Sensitivity sensitivity() const override;
    ToolResult execute(const ToolCall& call, SandboxState& state) const override;
};

}  // namespace sandbox
