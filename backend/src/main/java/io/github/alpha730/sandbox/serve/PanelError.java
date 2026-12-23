package io.github.alpha730.sandbox.serve;

/** A control-panel API refusal: the page shows the message ({"error": "..."}, C++ {@code ApiError}). */
public final class PanelError extends RuntimeException {

    private static final long serialVersionUID = 1L;
    private final int status;

    public PanelError(int status, String message) {
        super(message);
        this.status = status;
    }

    public int status() {
        return status;
    }
}
