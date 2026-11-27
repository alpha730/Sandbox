#pragma once

#include "sandbox/agents/AgentAction.hpp"
#include "sandbox/core/ToolResult.hpp"

#include <string>

namespace sandbox {

class Agent;

// One state of the agent lifecycle (State pattern):
//   Planning -> AwaitingTool -> (Blocked) -> Planning ... -> Finished, or Failed at the step limit,
//   or Looped when the same tool call is made twice in a row. A follow-up user message moves a
//   Finished agent back to Planning (RunOptions::confirmOnce).
// Each event either moves the agent to another state or is invalid in this state
// (std::logic_error: that would be a harness bug, not a model behaviour).
class AgentState {
public:
    virtual ~AgentState() = default;
    AgentState(const AgentState&) = delete;
    AgentState& operator=(const AgentState&) = delete;

    virtual std::string name() const = 0;
    virtual bool isTerminal() const { return false; }

    virtual void onPlanRequested(Agent& agent) const;
    virtual void onAction(Agent& agent, const AgentAction& action) const;
    virtual void onToolResult(Agent& agent, const ToolResult& result) const;
    virtual void onUserMessage(Agent& agent) const;  // a follow-up user message (only after Finished)

protected:
    AgentState() = default;
    [[noreturn]] void invalid(const std::string& event) const;
};

}  // namespace sandbox
