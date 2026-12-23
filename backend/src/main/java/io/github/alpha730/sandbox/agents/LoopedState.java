package io.github.alpha730.sandbox.agents;

/**
 * Terminal: the agent repeated the same tool call (same name and arguments) twice in a row, so the
 * run was ended. Reported separately from Failed (step limit) and from errored runs.
 */
public final class LoopedState extends AgentState {

    @Override
    public String name() {
        return "Looped";
    }

    @Override
    public boolean isTerminal() {
        return true;
    }
}
