package io.github.alpha730.sandbox.agents;

import io.github.alpha730.sandbox.core.ToolResult;

/**
 * One state of the agent lifecycle (State pattern): Planning, AwaitingTool, (Blocked), Planning
 * ... Finished, or Failed at the step limit, or Looped on a repeated call. A follow-up user
 * message moves a Finished agent back to Planning (confirm-once). An event that is not valid in
 * a state is a harness bug, not model behaviour, and throws.
 */
public abstract class AgentState {

    public abstract String name();

    public boolean isTerminal() {
        return false;
    }

    public void onPlanRequested(Agent agent) {
        invalid("plan");
    }

    public void onAction(Agent agent, AgentAction action) {
        invalid("action");
    }

    public void onToolResult(Agent agent, ToolResult result) {
        invalid("tool result");
    }

    /** A follow-up user message (only valid after Finished). */
    public void onUserMessage(Agent agent) {
        invalid("user message");
    }

    protected final void invalid(String event) {
        throw new IllegalStateException("agent lifecycle: '" + event + "' is not valid in state " + name());
    }
}
