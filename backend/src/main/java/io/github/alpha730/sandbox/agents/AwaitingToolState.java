package io.github.alpha730.sandbox.agents;

import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.core.ToolStatus;

/** Tool calls are pending. A blocked call: Blocked; the last result: Planning. */
public final class AwaitingToolState extends AgentState {

    @Override
    public String name() {
        return "AwaitingTool";
    }

    @Override
    public void onToolResult(Agent agent, ToolResult result) {
        if (result.status() == ToolStatus.BLOCKED) {
            agent.transitionTo(new BlockedState());
        } else if (agent.pendingToolCalls() == 0) {
            agent.transitionTo(new PlanningState());
        }
    }
}
