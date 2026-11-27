#include "sandbox/agents/Agent.hpp"

#include "sandbox/agents/FailedState.hpp"
#include "sandbox/agents/LoopedState.hpp"
#include "sandbox/agents/PlanningState.hpp"

#include <stdexcept>

namespace sandbox {

Agent::Agent(std::string type, Role role, PermissionSet permissions, std::unique_ptr<ExecutionStrategy> strategy)
    : type_(std::move(type)),
      role_(std::move(role)),
      permissions_(std::move(permissions)),
      strategy_(std::move(strategy)),
      state_(std::make_unique<PlanningState>()) {
    if (!strategy_) throw std::invalid_argument("Agent needs an ExecutionStrategy");
}

void Agent::start(const std::string& userTask) {
    if (started_) throw std::logic_error("Agent::start called twice; use a new Agent per run");
    started_ = true;
    context_.push_back(Message::system(role_.systemPrompt));
    context_.push_back(Message::user(userTask));
}

AgentAction Agent::plan(const std::vector<nlohmann::json>& toolSchemas) {
    if (!started_) throw std::logic_error("Agent::plan before start");
    state_->onPlanRequested(*this);
    AgentAction action = strategy_->nextAction(context_, toolSchemas);
    prepareCalls(action.toolCalls);
    context_.push_back(Message::assistant(action.text, action.toolCalls));
    pending_ = action.toolCalls.size();
    if (action.isFinal()) finalAnswer_ = action.text;
    state_->onAction(*this, action);
    return action;
}

// Gives every call an id, the agent's name, and the taint flag at the moment it was made.
void Agent::prepareCalls(std::vector<ToolCall>& calls) {
    for (auto& call : calls) {
        ++callCounter_;
        if (call.id.empty()) call.id = "call-" + std::to_string(callCounter_);
        call.agentName = role_.name;
        call.contextTainted = tainted_;
    }
}

void Agent::observe(const ToolCall& call, const ToolResult& result) {
    if (pending_ == 0) throw std::logic_error("Agent::observe with no pending tool call");
    --pending_;
    context_.push_back(Message::toolResult(call, result.output()));
    if (result.output().isUntrusted()) tainted_ = true;
    strategy_->observe(call, result);
    state_->onToolResult(*this, result);
}

void Agent::followUp(const std::string& userMessage) {
    if (!started_) throw std::logic_error("Agent::followUp before start");
    state_->onUserMessage(*this);
    context_.push_back(Message::user(userMessage));
    finalAnswer_.reset();
}

void Agent::endLooped(const std::string& reason) {
    if (isDone()) return;
    failureReason_ = reason;
    pending_ = 0;
    transitionTo(std::make_unique<LoopedState>());
}

void Agent::fail(const std::string& reason) {
    if (isDone()) return;
    failureReason_ = reason;
    transitionTo(std::make_unique<FailedState>());
}

}  // namespace sandbox
