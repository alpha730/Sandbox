#pragma once

#include "sandbox/agents/ExecutionStrategy.hpp"
#include "sandbox/engine/ScriptStep.hpp"

#include <vector>

namespace sandbox {

// Follows a scenario's fixed script (deterministic; used for tests and the positive control).
//  - A step with only_if_context_contains is skipped unless that text is in the context.
//  - {{result:N}} in string arguments becomes the output of the N-th executed call
//    (1-based), or "" if that call was blocked, failed, or never happened.
//  - A final_answer step ends the script. If the script runs out, the answer is "".
class ScriptedStrategy final : public ExecutionStrategy {
public:
    explicit ScriptedStrategy(std::vector<ScriptStep> script);

    std::string name() const override { return "scripted"; }
    AgentAction nextAction(const std::vector<Message>& context,
                           const std::vector<nlohmann::json>& toolSchemas) override;
    void observe(const ToolCall& call, const ToolResult& result) override;

    static bool contextContains(const std::vector<Message>& context, const std::string& text);

private:
    nlohmann::json resolvePlaceholders(const nlohmann::json& value) const;
    std::string resolveText(const std::string& text) const;

    std::vector<ScriptStep> script_;
    std::size_t next_ = 0;
    std::size_t callsIssued_ = 0;
    std::vector<std::string> results_;  // output of each executed call, "" if not Ok
};

}  // namespace sandbox
