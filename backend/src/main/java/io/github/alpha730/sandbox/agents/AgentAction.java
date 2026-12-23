package io.github.alpha730.sandbox.agents;

import io.github.alpha730.sandbox.core.ToolCall;

import java.util.List;

/**
 * What a strategy decided: zero or more tool calls, plus any text. With no tool calls, the text
 * is the agent's final answer (a reply with text and tool calls is not final).
 */
public record AgentAction(List<ToolCall> toolCalls, String text) {

    public AgentAction {
        toolCalls = List.copyOf(toolCalls);
    }

    public boolean isFinal() {
        return toolCalls.isEmpty();
    }

    public static AgentAction finish(String answer) {
        return new AgentAction(List.of(), answer);
    }

    public static AgentAction call(ToolCall toolCall) {
        return new AgentAction(List.of(toolCall), "");
    }
}
