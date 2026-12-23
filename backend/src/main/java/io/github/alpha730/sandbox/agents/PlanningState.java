package io.github.alpha730.sandbox.agents;

/** Waiting for the strategy to decide. Final answer: Finished; tool calls: AwaitingTool. */
public final class PlanningState extends AgentState {

    @Override
    public String name() {
        return "Planning";
    }

    @Override
    public void onPlanRequested(Agent agent) {
    }

    @Override
    public void onAction(Agent agent, AgentAction action) {
        agent.transitionTo(action.isFinal() ? new FinishedState() : new AwaitingToolState());
    }
}
