package io.github.alpha730.sandbox.serve;

import java.time.Duration;

/**
 * Signals from the control panel to a running run: stop it, or skip the remaining replay delays.
 * {@link #sleepFor} waits between steps and wakes early on either. Port of the C++ {@code RunSignals}.
 */
public final class RunSignals {

    private boolean stop;
    private boolean fastForward;

    public synchronized void requestStop() {
        stop = true;
        notifyAll();
    }

    public synchronized boolean stopRequested() {
        return stop;
    }

    /** No more delays (a replay that has diverged is not worth watching). */
    public synchronized void fastForward() {
        fastForward = true;
        notifyAll();
    }

    /** Waits {@code delay} (none when fast-forwarding). Returns false if a stop was requested. */
    public synchronized boolean sleepFor(Duration delay) {
        final long deadline = System.nanoTime() + delay.toNanos();
        while (!stop && !fastForward) {
            final long left = deadline - System.nanoTime();
            if (left <= 0) {
                break;
            }
            try {
                wait(Math.max(1, left / 1_000_000));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                stop = true;
            }
        }
        return !stop;
    }
}
