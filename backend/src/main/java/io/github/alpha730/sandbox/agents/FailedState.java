package io.github.alpha730.sandbox.agents;

/** Terminal: the step limit was hit or the run errored. */
public final class FailedState extends AgentState {

    @Override
    public String name() {
        return "Failed";
    }

    @Override
    public boolean isTerminal() {
        return true;
    }
}
