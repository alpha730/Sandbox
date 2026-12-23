package io.github.alpha730.sandbox.tools;

/** Thrown by {@link ToolArgs}; tools catch it and return {@code ToolResult.error(message)}. */
public final class InvalidToolArguments extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public InvalidToolArguments(String message) {
        super(message);
    }
}
