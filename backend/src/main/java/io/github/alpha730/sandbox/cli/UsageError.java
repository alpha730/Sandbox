package io.github.alpha730.sandbox.cli;

/** Bad command-line arguments: the CLI prints the message and the usage, exit code 2. */
public final class UsageError extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public UsageError(String message) {
        super(message);
    }
}
