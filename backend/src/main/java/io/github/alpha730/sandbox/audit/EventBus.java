package io.github.alpha730.sandbox.audit;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.TimeUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Observer subject. Publishers (engine, gateway) call {@link #publish}; subscribed listeners are
 * notified in subscription order. Stamps every event with the current run id and the time.
 */
public final class EventBus {

    private final List<EventListener> listeners = new ArrayList<>();
    private String runId = "";

    public void subscribe(EventListener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void unsubscribe(EventListener listener) {
        listeners.remove(listener);
    }

    /** The run id stamped on every event published from now on. */
    public void setRunId(String id) {
        runId = id;
    }

    public String runId() {
        return runId;
    }

    public void publish(EventType type, JsonNode payload) {
        final Event event = new Event(type, runId, TimeUtil.nowIso8601Utc(), payload);
        for (EventListener listener : List.copyOf(listeners)) {
            listener.onEvent(event);
        }
    }
}
