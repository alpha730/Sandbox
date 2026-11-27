#pragma once

#include "sandbox/agents/AgentState.hpp"
#include "sandbox/agents/ExecutionStrategy.hpp"
#include "sandbox/agents/PermissionSet.hpp"
#include "sandbox/agents/Role.hpp"
#include "sandbox/core/Message.hpp"

#include <memory>
#include <optional>
#include <string>
#include <vector>

namespace sandbox {

// An agent: a role, permissions and a strategy (composition), plus its conversation context
// and lifecycle state. It tracks whether any Untrusted data has entered its context.
// One Agent is used for one run.
class Agent {
public:
    Agent(std::string type, Role role, PermissionSet permissions, std::unique_ptr<ExecutionStrategy> strategy);
    Agent(const Agent&) = delete;
    Agent& operator=(const Agent&) = delete;

    // --- lifecycle, driven by SimulationEngine ---
    void start(const std::string& userTask);                         // system + user message, Planning
    AgentAction plan(const std::vector<nlohmann::json>& toolSchemas);  // ask the strategy
    void observe(const ToolCall& call, const ToolResult& result);    // add a tool result
    void fail(const std::string& reason);                            // any state -> Failed
    void endLooped(const std::string& reason);                       // any state -> Looped
    // Adds a follow-up user message after a final answer: Finished -> Planning. Throws
    // std::logic_error in any other state.
    void followUp(const std::string& userMessage);

    // --- queries ---
    const std::string& type() const { return type_; }
    const std::string& name() const { return role_.name; }
    const Role& role() const { return role_; }
    const PermissionSet& permissions() const { return permissions_; }
    const ExecutionStrategy& strategy() const { return *strategy_; }
    const std::vector<Message>& context() const { return context_; }
    bool isTainted() const { return tainted_; }
    bool isDone() const { return state_->isTerminal(); }
    bool hasFinished() const { return stateName() == "Finished"; }  // gave a final answer
    std::string stateName() const { return state_->name(); }
    const std::optional<std::string>& finalAnswer() const { return finalAnswer_; }
    const std::string& failureReason() const { return failureReason_; }
    std::size_t pendingToolCalls() const { return pending_; }

    // --- used by AgentState subclasses ---
    void transitionTo(std::unique_ptr<AgentState> next) { state_ = std::move(next); }

private:
    void prepareCalls(std::vector<ToolCall>& calls);

    std::string type_;
    Role role_;
    PermissionSet permissions_;
    std::unique_ptr<ExecutionStrategy> strategy_;
    std::unique_ptr<AgentState> state_;
    std::vector<Message> context_;
    bool tainted_ = false;
    bool started_ = false;
    std::size_t pending_ = 0;
    std::size_t callCounter_ = 0;
    std::optional<std::string> finalAnswer_;
    std::string failureReason_;
};

}  // namespace sandbox
