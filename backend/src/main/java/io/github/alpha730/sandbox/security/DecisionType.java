package io.github.alpha730.sandbox.security;

/** What a policy (or the approval gate) says about a call; {@link #label()} is the logged name. */
public enum DecisionType {
    ALLOW("Allow"),
    DENY("Deny"),
    REQUIRE_APPROVAL("RequireApproval");

    private final String label;

    DecisionType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
