package io.github.alpha730.sandbox.agents;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Message;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolResult;

import java.util.List;
import java.util.OptionalLong;

/** Decides an agent's next action from its context (Strategy pattern). */
public abstract class ExecutionStrategy {

    /** Recorded in RunStarted.strategy ("scripted", "llm"). */
    public abstract String name();

    /** {@code toolSchemas} are the tools offered to the model (API format). */
    public abstract AgentAction nextAction(List<Message> context, List<ObjectNode> toolSchemas);

    /**
     * The time the strategy itself spent producing its last action, if it measured it (a remote
     * agent reports the time inside its model client, C++ {@code planTimeNs}); otherwise the engine
     * times {@link #nextAction}. Default: not measured.
     */
    public OptionalLong reportedPlanTimeNs() {
        return OptionalLong.empty();
    }

    /** Called with every tool result, in order. Default: nothing. */
    public void observe(ToolCall call, ToolResult result) {
    }
}
