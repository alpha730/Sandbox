package io.github.alpha730.sandbox.core;

/** The outcome kind of a tool call. */
public enum ToolStatus {
    OK("Ok"),
    BLOCKED("Blocked"),
    ERROR("Error");

    private final String label;

    ToolStatus(String label) {
        this.label = label;
    }

    /** The name written to logs ("Ok", "Blocked", "Error"). */
    public String label() {
        return label;
    }
}
