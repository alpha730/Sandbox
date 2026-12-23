package io.github.alpha730.sandbox.testing;

import io.github.alpha730.sandbox.audit.Event;
import io.github.alpha730.sandbox.audit.EventListener;
import io.github.alpha730.sandbox.audit.EventType;

import java.util.ArrayList;
import java.util.List;

/** Records every event, so tests can assert on what was published. */
public final class RecordingListener implements EventListener {

    public final List<Event> events = new ArrayList<>();

    @Override
    public void onEvent(Event event) {
        events.add(event);
    }

    public List<Event> ofType(EventType type) {
        return events.stream().filter(e -> e.type() == type).toList();
    }
}
