package io.github.alpha730.sandbox.serve;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.CanonicalJson;

import java.util.ArrayList;
import java.util.List;

/**
 * The Server-Sent Events of one run, kept in order so any number of page connections can read
 * them, also after the run ended (a reopened page, a reconnect with Last-Event-ID). Thread-safe:
 * the run appends, HTTP threads read. Port of the C++ {@code RunChannel}.
 */
public final class RunChannel {

    private final List<String> frames = new ArrayList<>();
    private boolean closed;

    /**
     * One SSE frame. The data is one line of JSON (newlines inside strings are escaped), so log
     * text can never start a new SSE field or end the event early.
     */
    public static String frame(int id, String event, JsonNode data) {
        return "id: " + id + "\nevent: " + event + "\ndata: " + CanonicalJson.dump(data) + "\n\n";
    }

    /** Appends one frame; returns its id. */
    public synchronized int append(String event, JsonNode data) {
        if (closed) {
            return frames.size();
        }
        final int id = frames.size();
        frames.add(frame(id, event, data));
        notifyAll();
        return id;
    }

    /** No more frames; readers finish once they have read everything. */
    public synchronized void close() {
        closed = true;
        notifyAll();
    }

    /**
     * The frames from index {@code from} on, waiting up to {@code timeoutMs} if there are none yet.
     * {@code more[0]} is false once the channel is closed and the result holds the last frames.
     */
    public synchronized List<String> waitFrom(int from, long timeoutMs, boolean[] more) {
        final long deadline = System.nanoTime() + timeoutMs * 1_000_000;
        while (frames.size() <= from && !closed) {
            final long left = deadline - System.nanoTime();
            if (left <= 0) {
                break;
            }
            try {
                wait(Math.max(1, left / 1_000_000));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        more[0] = !closed;
        return from < frames.size() ? new ArrayList<>(frames.subList(from, frames.size())) : List.of();
    }

    public synchronized int size() {
        return frames.size();
    }

    public synchronized boolean closed() {
        return closed;
    }

    /** Every frame so far (tests). */
    public synchronized List<String> frames() {
        return List.copyOf(frames);
    }
}
