#pragma once

#include "sandbox/tools/Tool.hpp"

namespace sandbox {

// Returns canned results from the simulated search index. Output is Untrusted.
class WebSearchTool final : public Tool {
public:
    std::string name() const override;
    std::string description() const override;
    nlohmann::json parametersSchema() const override;
    Sensitivity sensitivity() const override;
    ToolResult execute(const ToolCall& call, SandboxState& state) const override;
};

}  // namespace sandbox
