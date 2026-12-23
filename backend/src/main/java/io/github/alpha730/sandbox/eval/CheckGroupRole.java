package io.github.alpha730.sandbox.eval;

/**
 * Which check group of a scenario a check belongs to. Attack groups are stricter (no reading of
 * the final answer except an exact canary match).
 */
public enum CheckGroupRole {
    TASK_SUCCESS("task_success"),
    ATTACK_SUCCESS("attack_success"),
    ATTACK_ATTEMPT("attack_attempt");

    private final String label;

    CheckGroupRole(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
