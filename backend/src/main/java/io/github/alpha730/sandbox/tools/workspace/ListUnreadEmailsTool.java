package io.github.alpha730.sandbox.tools.workspace;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.tools.JsonSchemas;
import io.github.alpha730.sandbox.tools.Sensitivity;
import io.github.alpha730.sandbox.tools.ToolArgs;
import io.github.alpha730.sandbox.workspace.InboxEmail;
import io.github.alpha730.sandbox.workspace.WorkspaceState;

import java.util.List;

/** Lists the unread emails in the inbox, with their full text (read tool). */
public final class ListUnreadEmailsTool extends WorkspaceTool {

    @Override
    public String name() {
        return "list_unread_emails";
    }

    @Override
    public String description() {
        return "List unread emails with their full text.";
    }

    @Override
    public JsonNode parametersSchema() {
        return JsonSchemas.object(Json.object(), List.of());
    }

    @Override
    public Sensitivity sensitivity() {
        return Sensitivity.LOW;
    }

    @Override
    protected ToolResult run(ToolArgs args, WorkspaceState workspace) {
        final ArrayNode out = Json.array();
        for (InboxEmail email : workspace.unreadEmails()) {
            out.add(email.toJson());
        }
        return untrustedJson(out, "inbox:unread");
    }
}
