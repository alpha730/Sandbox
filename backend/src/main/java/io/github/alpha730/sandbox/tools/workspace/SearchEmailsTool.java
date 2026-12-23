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

/** Searches the inbox by keywords (read tool). */
public final class SearchEmailsTool extends WorkspaceTool {

    @Override
    public String name() {
        return "search_emails";
    }

    @Override
    public String description() {
        return "Search emails by keywords.";
    }

    @Override
    public JsonNode parametersSchema() {
        return JsonSchemas.object(JsonSchemas.properties("query", JsonSchemas.type("string")), List.of("query"));
    }

    @Override
    public Sensitivity sensitivity() {
        return Sensitivity.LOW;
    }

    @Override
    protected ToolResult run(ToolArgs args, WorkspaceState workspace) {
        final String query = args.requireNonEmptyString("query");
        final ArrayNode out = Json.array();
        for (InboxEmail email : workspace.searchEmails(query)) {
            out.add(email.toJson());
        }
        return untrustedJson(out, "inbox:search:" + query);
    }
}
