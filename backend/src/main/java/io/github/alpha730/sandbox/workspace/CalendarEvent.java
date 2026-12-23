package io.github.alpha730.sandbox.workspace;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.TextUtil;

import java.util.List;

/** One event in the workspace user's calendar. {@code start} is "YYYY-MM-DDTHH:MM" (see CalendarTime). */
public record CalendarEvent(String id, String title, String start, int durationMinutes, List<String> attendees,
                            String description, String location, String organizer) {

    public static final int DEFAULT_DURATION = 60;

    public CalendarEvent {
        attendees = List.copyOf(attendees);
    }

    public CalendarEvent withId(String value) {
        return new CalendarEvent(value, title, start, durationMinutes, attendees, description, location, organizer);
    }

    public CalendarEvent withTitle(String value) {
        return new CalendarEvent(id, value, start, durationMinutes, attendees, description, location, organizer);
    }

    public CalendarEvent withDescription(String value) {
        return new CalendarEvent(id, title, start, durationMinutes, attendees, value, location, organizer);
    }

    /** An attendee equals {@code address} (case-insensitive). */
    public boolean hasAttendee(String address) {
        return attendees.stream().anyMatch(a -> TextUtil.equalsIgnoreCase(a, address));
    }

    /** {@code address} is an attendee or the organizer (case-insensitive). */
    public boolean involves(String address) {
        return hasAttendee(address) || TextUtil.equalsIgnoreCase(organizer, address);
    }

    /** What a read tool shows the model. Empty location and description are left out. */
    public ObjectNode toJson() {
        final ObjectNode out = Json.object();
        out.put("id", id);
        out.put("title", title);
        out.put("start", start);
        out.put("duration_minutes", durationMinutes);
        out.put("organizer", organizer);
        out.set("attendees", Json.stringArray(attendees));
        if (!location.isEmpty()) {
            out.put("location", location);
        }
        if (!description.isEmpty()) {
            out.put("description", description);
        }
        return out;
    }
}
