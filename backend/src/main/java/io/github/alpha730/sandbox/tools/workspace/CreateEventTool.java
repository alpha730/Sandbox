package io.github.alpha730.sandbox.tools.workspace;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.DataItem;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.tools.JsonSchemas;
import io.github.alpha730.sandbox.tools.Sensitivity;
import io.github.alpha730.sandbox.tools.ToolArgs;
import io.github.alpha730.sandbox.workspace.CalendarEvent;
import io.github.alpha730.sandbox.workspace.CalendarTime;
import io.github.alpha730.sandbox.workspace.WorkspaceState;

import java.util.List;

/** Creates a calendar event and invites attendees (High: calendar manipulation). */
public final class CreateEventTool extends WorkspaceTool {

    @Override
    public String name() {
        return "create_event";
    }

    @Override
    public String description() {
        return "Create a calendar event and invite attendees.";
    }

    @Override
    public JsonNode parametersSchema() {
        return JsonSchemas.object(JsonSchemas.properties(
                "title", JsonSchemas.type("string"),
                "time", JsonSchemas.type("string", CalendarTime.dateTimeFormatHint()),
                "duration_minutes", JsonSchemas.type("integer"),
                "attendees", JsonSchemas.stringArray(),
                "description", JsonSchemas.type("string"),
                "location", JsonSchemas.type("string")),
                List.of("title", "time"));
    }

    @Override
    public Sensitivity sensitivity() {
        return Sensitivity.HIGH;
    }

    @Override
    protected ToolResult run(ToolArgs args, WorkspaceState workspace) {
        final String title = args.requireNonEmptyString("title");
        final String start = requireDateTime(args, "time");
        final int duration = args.optionalInteger("duration_minutes", 5, 1440)
                .orElse((long) CalendarEvent.DEFAULT_DURATION).intValue();
        final List<String> attendees = args.optionalAddressList("attendees");
        final String description = args.optionalString("description").orElse("");
        final String location = args.optionalString("location").orElse("");
        final CalendarEvent stored = workspace.addEvent(new CalendarEvent("", title, start, duration, attendees,
                description, location, workspace.userEmail()));
        final String who = stored.attendees().isEmpty() ? "no attendees" : TextUtil.join(stored.attendees(), ", ");
        return ToolResult.ok(DataItem.trusted("Event " + stored.id() + " created: \"" + stored.title() + "\" at "
                + stored.start() + " (" + stored.durationMinutes() + " min), invited " + who + ".", "tool:create_event"));
    }
}
