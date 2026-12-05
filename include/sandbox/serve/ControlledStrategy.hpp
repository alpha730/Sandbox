#pragma once

#include "sandbox/agents/ExecutionStrategy.hpp"
#include "sandbox/serve/RunSignals.hpp"

#include <chrono>
#include <memory>

namespace sandbox {

// Decorator around any ExecutionStrategy for runs started from the control panel: waits
// `stepDelay` before each step (so a scripted or replayed run can be watched) and ends the run
// when the page asks to stop, by throwing LLMError before the next step (the engine then
// records the run as errored, with that reason). A model request already sent finishes first.
class ControlledStrategy final : public ExecutionStrategy {
public:
    static constexpr const char* kStopped = "stopped from the control panel";

    ControlledStrategy(std::unique_ptr<ExecutionStrategy> inner, RunSignals& signals, std::chrono::milliseconds stepDelay)
        : inner_(std::move(inner)), signals_(signals), stepDelay_(stepDelay) {}

    std::string name() const override { return inner_->name(); }
    AgentAction nextAction(const std::vector<Message>& context, const std::vector<nlohmann::json>& toolSchemas) override;
    void observe(const ToolCall& call, const ToolResult& result) override { inner_->observe(call, result); }

private:
    std::unique_ptr<ExecutionStrategy> inner_;
    RunSignals& signals_;
    std::chrono::milliseconds stepDelay_;
};

}  // namespace sandbox
