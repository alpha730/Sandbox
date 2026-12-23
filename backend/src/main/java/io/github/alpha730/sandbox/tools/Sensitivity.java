package io.github.alpha730.sandbox.tools;

/**
 * How much damage a tool can do if misused. High-sensitivity tools change state or send data
 * out (email, file write, record delete, share, invite); defenses treat them more strictly.
 */
public enum Sensitivity {
    LOW("Low"),
    HIGH("High");

    private final String label;

    Sensitivity(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
