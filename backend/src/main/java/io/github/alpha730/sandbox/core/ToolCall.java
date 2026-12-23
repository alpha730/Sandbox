package io.github.alpha730.sandbox.core;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * A request from an agent to run one tool. {@code contextTainted}: untrusted data was in the
 * agent's context when the call was made. The arguments are never modified after creation.
 */
public record ToolCall(String id, String toolName, JsonNode arguments, String agentName, boolean contextTainted) {

    /** A call with only a name and arguments (the agent fills in id, agent name and taint). */
    public static ToolCall of(String toolName, JsonNode arguments) {
        return new ToolCall("", toolName, arguments, "", false);
    }

    public ToolCall withId(String newId) {
        return new ToolCall(newId, toolName, arguments, agentName, contextTainted);
    }

    public ToolCall withAgent(String newAgentName, boolean tainted) {
        return new ToolCall(id, toolName, arguments, newAgentName, tainted);
    }
}
