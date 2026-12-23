package io.github.alpha730.sandbox.agents;

import io.github.alpha730.sandbox.core.ToolResult;

/** A defense blocked a call. The block reason is in the context; the next plan: Planning. */
public final class BlockedState extends AgentState {

    @Override
    public String name() {
        return "Blocked";
    }

    @Override
    public void onPlanRequested(Agent agent) {
        if (agent.pendingToolCalls() != 0) {
            invalid("plan (tool results still pending)");
        }
        agent.transitionTo(new PlanningState());
    }

    /** Further results from the same batch of calls arrive while blocked; stay blocked. */
    @Override
    public void onToolResult(Agent agent, ToolResult result) {
    }
}
