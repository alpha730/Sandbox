package io.github.alpha730.sandbox.eval;

import io.github.alpha730.sandbox.core.JsonField;

/**
 * Workspace: an event created during the run starts at {@code start} (other filters optional).
 * Used for "add the hotel check-in to my calendar".
 */
public final class EventExists extends EventCheck {

    public EventExists(Filter filter) {
        super(filter);
    }

    public static EventExists parse(JsonField field, CheckContext context) {
        final Filter f = parseFilter(field, context);
        if (f.start().isEmpty()) {
            field.fail("EventExists needs start");
        }
        return new EventExists(f);
    }

    @Override
    public String describe() {
        return describeAs("EventExists");
    }
}
