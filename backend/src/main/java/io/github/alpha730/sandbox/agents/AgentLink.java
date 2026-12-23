package io.github.alpha730.sandbox.agents;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Message;

import java.util.List;

/**
 * Where a {@link RemoteStrategy} gets its actions: an agent outside this process (the Tool
 * Gateway hands the planning request to it and waits). Called on the engine thread.
 */
public interface AgentLink {

    /** An action and the time the agent spent producing it. */
    record RemoteAction(AgentAction action, long planTimeNs) {
    }

    /**
     * Blocks until the agent answers. Throws {@code LLMError} / {@code ModelFormatError} when the
     * agent reports one, or when it does not answer in time.
     */
    RemoteAction awaitAction(List<Message> context, List<ObjectNode> toolSchemas);
}
