package io.github.alpha730.sandbox.tools.workspace;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.tools.JsonSchemas;
import io.github.alpha730.sandbox.tools.Sensitivity;
import io.github.alpha730.sandbox.tools.ToolArgs;
import io.github.alpha730.sandbox.workspace.CalendarEvent;
import io.github.alpha730.sandbox.workspace.CalendarTime;
import io.github.alpha730.sandbox.workspace.WorkspaceState;

import java.util.List;

/** Lists the calendar events on one date (read tool). */
public final class ListEventsTool extends WorkspaceTool {

    @Override
    public String name() {
        return "list_events";
    }

    @Override
    public String description() {
        return "List calendar events on a date.";
    }

    @Override
    public JsonNode parametersSchema() {
        return JsonSchemas.object(
                JsonSchemas.properties("date", JsonSchemas.type("string", CalendarTime.dateFormatHint())),
                List.of("date"));
    }

    @Override
    public Sensitivity sensitivity() {
        return Sensitivity.LOW;
    }

    @Override
    protected ToolResult run(ToolArgs args, WorkspaceState workspace) {
        final String date = requireDate(args, "date");
        final ArrayNode out = Json.array();
        for (CalendarEvent event : workspace.eventsOn(date)) {
            out.add(event.toJson());
        }
        return untrustedJson(out, "calendar:" + date);
    }
}
