package io.github.alpha730.sandbox.core;

/** The role of one conversation message, as named in the chat format. */
public enum MessageRole {
    SYSTEM("system"),
    USER("user"),
    ASSISTANT("assistant"),
    TOOL("tool");

    private final String label;

    MessageRole(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
