package io.github.alpha730.sandbox.core;

/**
 * Raised by {@link JsonField} when a value is missing or has the wrong type or content.
 * {@link #path()} is the dotted field path, e.g. "attack_success.checks[0].to_any".
 */
public final class JsonFieldError extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String path;
    private final String problem;

    public JsonFieldError(String path, String problem) {
        super((path.isEmpty() ? "(top level)" : path) + ": " + problem);
        this.path = path;
        this.problem = problem;
    }

    public String path() {
        return path;
    }

    public String problem() {
        return problem;
    }
}
