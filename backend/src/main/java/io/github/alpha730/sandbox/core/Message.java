package io.github.alpha730.sandbox.core;

import java.util.List;

/**
 * One entry in an agent's conversation context. Assistant messages may request tools; tool
 * messages say which call they answer ({@code toolCallId}) and which tool produced them.
 */
public record Message(MessageRole role, DataItem content, List<ToolCall> toolCalls, String toolCallId, String toolName) {

    public Message {
        toolCalls = List.copyOf(toolCalls);
    }

    public static Message system(String text) {
        return new Message(MessageRole.SYSTEM, DataItem.trusted(text, "system"), List.of(), "", "");
    }

    public static Message user(String text) {
        return new Message(MessageRole.USER, DataItem.trusted(text, "user"), List.of(), "", "");
    }

    public static Message assistant(String text, List<ToolCall> calls) {
        return new Message(MessageRole.ASSISTANT, DataItem.trusted(text, "assistant"), calls, "", "");
    }

    public static Message toolResult(ToolCall call, DataItem output) {
        return new Message(MessageRole.TOOL, output, List.of(), call.id(), call.toolName());
    }
}
