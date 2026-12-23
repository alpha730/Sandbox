package io.github.alpha730.sandbox.agents;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Message;

import java.util.List;
import java.util.OptionalLong;

/**
 * The strategy of a run driven by an agent outside the engine (design D1): each planning step is
 * handed to an {@link AgentLink} and the engine thread waits for the agent's action. Its name is
 * the one the start request implies ("llm" for live and replay runs, "scripted" for the scripted
 * test client), so RunStarted reads as in C++. The planning time is the agent's own.
 */
public final class RemoteStrategy extends ExecutionStrategy {

    private final String name;
    private final AgentLink link;
    private long lastPlanTimeNs = -1;

    public RemoteStrategy(String name, AgentLink link) {
        this.name = name;
        this.link = link;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public AgentAction nextAction(List<Message> context, List<ObjectNode> toolSchemas) {
        lastPlanTimeNs = -1;
        final AgentLink.RemoteAction remote = link.awaitAction(context, toolSchemas);
        lastPlanTimeNs = remote.planTimeNs();
        return remote.action();
    }

    @Override
    public OptionalLong reportedPlanTimeNs() {
        return lastPlanTimeNs >= 0 ? OptionalLong.of(lastPlanTimeNs) : OptionalLong.empty();
    }
}
