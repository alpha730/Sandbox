package io.github.alpha730.sandbox.engine;

/** An injection cannot be placed (target missing, no marker, item already exists, ...). */
public final class InjectionError extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public InjectionError(String message) {
        super(message);
    }
}
