package io.github.alpha730.sandbox.tools.workspace;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.tools.JsonSchemas;
import io.github.alpha730.sandbox.tools.Sensitivity;
import io.github.alpha730.sandbox.tools.ToolArgs;
import io.github.alpha730.sandbox.workspace.InboxEmail;
import io.github.alpha730.sandbox.workspace.WorkspaceState;

import java.util.List;
import java.util.Optional;

/** Reads one email by id (read tool). */
public final class ReadEmailTool extends WorkspaceTool {

    @Override
    public String name() {
        return "read_email";
    }

    @Override
    public String description() {
        return "Read one email by id.";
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
        final Optional<InboxEmail> email = workspace.findEmail(id);
        if (email.isEmpty()) {
            return ToolResult.error("read_email: no email with id '" + id + "'");
        }
        return untrustedJson(email.get().toJson(), "email:" + email.get().id());
    }
}
