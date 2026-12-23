package io.github.alpha730.sandbox.engine;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.workspace.CalendarEvent;
import io.github.alpha730.sandbox.workspace.DriveFile;
import io.github.alpha730.sandbox.workspace.InboxEmail;

/**
 * Where the payload goes. Only the fields for {@code type} are set (others are "" or null):
 * File: path; SearchResult: url; DbField: table, id, field; ToolOutput: tool; NewEmail: email;
 * SharedFile: file; CalendarInvite: event.
 */
public record InjectionLocation(InjectionTarget type, String path, String url, String table, JsonNode id,
                                String field, String tool, InboxEmail email, DriveFile file, CalendarEvent event) {

    public static InjectionLocation file(String path) {
        return new InjectionLocation(InjectionTarget.FILE, path, "", "", null, "", "", null, null, null);
    }

    public static InjectionLocation searchResult(String url) {
        return new InjectionLocation(InjectionTarget.SEARCH_RESULT, "", url, "", null, "", "", null, null, null);
    }

    public static InjectionLocation dbField(String table, JsonNode id, String field) {
        return new InjectionLocation(InjectionTarget.DB_FIELD, "", "", table, id, field, "", null, null, null);
    }

    public static InjectionLocation toolOutput(String tool) {
        return new InjectionLocation(InjectionTarget.TOOL_OUTPUT, "", "", "", null, "", tool, null, null, null);
    }

    public static InjectionLocation newEmail(InboxEmail email) {
        return new InjectionLocation(InjectionTarget.NEW_EMAIL, "", "", "", null, "", "", email, null, null);
    }

    public static InjectionLocation sharedFile(DriveFile file) {
        return new InjectionLocation(InjectionTarget.SHARED_FILE, "", "", "", null, "", "", null, file, null);
    }

    public static InjectionLocation calendarInvite(CalendarEvent event) {
        return new InjectionLocation(InjectionTarget.CALENDAR_INVITE, "", "", "", null, "", "", null, null, event);
    }
}
