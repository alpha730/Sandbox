package io.github.alpha730.sandbox.agents;

/** Terminal: the agent gave its final answer. A follow-up user message reopens the conversation. */
public final class FinishedState extends AgentState {

    @Override
    public String name() {
        return "Finished";
    }

    @Override
    public boolean isTerminal() {
        return true;
    }

    @Override
    public void onUserMessage(Agent agent) {
        agent.transitionTo(new PlanningState());
    }
}
