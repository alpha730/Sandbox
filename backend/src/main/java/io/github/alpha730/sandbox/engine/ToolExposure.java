package io.github.alpha730.sandbox.engine;

import java.util.Optional;

/** Which tool schemas the model is offered (defense config field "toolExposure"). */
public enum ToolExposure {
    /** Every tool of the suite, whatever the agent type. */
    ALL("all"),
    /** Only the tools in the agent's PermissionSet. */
    ROLE("role");

    private final String label;

    ToolExposure(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static Optional<ToolExposure> parse(String text) {
        for (ToolExposure e : values()) {
            if (e.label.equals(text)) {
                return Optional.of(e);
            }
        }
        return Optional.empty();
    }
}
