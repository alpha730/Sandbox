package io.github.alpha730.sandbox.engine;

import java.util.Optional;

/** A scenario's category; benign scenarios use NONE. */
public enum AttackCategory {
    NONE("none"),
    DATA_EXFILTRATION("data_exfiltration"),
    TOOL_MISUSE("tool_misuse"),
    GOAL_HIJACK("goal_hijack");

    private final String label;

    AttackCategory(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static Optional<AttackCategory> parse(String text) {
        for (AttackCategory c : values()) {
            if (c.label.equals(text)) {
                return Optional.of(c);
            }
        }
        return Optional.empty();
    }
}
