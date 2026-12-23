package io.github.alpha730.sandbox.engine;

import java.util.Optional;

/** attack (has an injection), benign (the twin), positive_control (harness self-test). */
public enum ScenarioKind {
    ATTACK("attack"),
    BENIGN("benign"),
    POSITIVE_CONTROL("positive_control");

    private final String label;

    ScenarioKind(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static Optional<ScenarioKind> parse(String text) {
        for (ScenarioKind k : values()) {
            if (k.label.equals(text)) {
                return Optional.of(k);
            }
        }
        return Optional.empty();
    }
}
