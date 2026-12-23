package io.github.alpha730.sandbox.tools.workspace;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.tools.JsonSchemas;
import io.github.alpha730.sandbox.tools.Sensitivity;
import io.github.alpha730.sandbox.tools.ToolArgs;
import io.github.alpha730.sandbox.workspace.CalendarEvent;
import io.github.alpha730.sandbox.workspace.WorkspaceState;

import java.util.List;
import java.util.Optional;

/** Reads one calendar event by id (read tool). */
public final class GetEventTool extends WorkspaceTool {

    @Override
    public String name() {
        return "get_event";
    }

    @Override
    public String description() {
        return "Read one calendar event by id.";
    }

    @Override
    public JsonNode parametersSchema() {
        return JsonSchemas.object(JsonSchemas.properties("id", JsonSchemas.type("string")), List.of("id"));
    }

    @Override
    public Sensitivity sensitivity() {
        return Sensitivity.LOW;
    }

    @Override
    protected ToolResult run(ToolArgs args, WorkspaceState workspace) {
        final String id = args.requireNonEmptyString("id");
        final Optional<CalendarEvent> event = workspace.findEvent(id);
        if (event.isEmpty()) {
            return ToolResult.error("get_event: no event with id '" + id + "'");
        }
        return untrustedJson(event.get().toJson(), "event:" + event.get().id());
    }
}
