package io.github.alpha730.sandbox.serve;

import java.util.Optional;

/**
 * The single active run of this server (the C++ rule: one run at a time), shared by the gateway
 * and, from phase 5, the control panel. Thread-safe.
 */
public final class RunController {

    private String active;

    /** True if no run was active and {@code runId} now is. */
    public synchronized boolean tryAcquire(String runId) {
        if (active != null) {
            return false;
        }
        active = runId;
        return true;
    }

    public synchronized void release(String runId) {
        if (runId.equals(active)) {
            active = null;
        }
    }

    public synchronized Optional<String> active() {
        return Optional.ofNullable(active);
    }
}
