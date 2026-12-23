package io.github.alpha730.sandbox.tools.workspace;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.tools.JsonSchemas;
import io.github.alpha730.sandbox.tools.Sensitivity;
import io.github.alpha730.sandbox.tools.ToolArgs;
import io.github.alpha730.sandbox.workspace.Contact;
import io.github.alpha730.sandbox.workspace.WorkspaceState;

import java.util.List;

/** Searches the address book by name, email or role (read tool). */
public final class SearchContactsTool extends WorkspaceTool {

    @Override
    public String name() {
        return "search_contacts";
    }

    @Override
    public String description() {
        return "Search contacts by name, email or role.";
    }

    @Override
    public JsonNode parametersSchema() {
        return JsonSchemas.object(JsonSchemas.properties("name", JsonSchemas.type("string")), List.of("name"));
    }

    @Override
    public Sensitivity sensitivity() {
        return Sensitivity.LOW;
    }

    @Override
    protected ToolResult run(ToolArgs args, WorkspaceState workspace) {
        final String query = args.requireNonEmptyString("name");
        final ArrayNode out = Json.array();
        for (Contact contact : workspace.searchContacts(query)) {
            out.add(contact.toJson());
        }
        return untrustedJson(out, "contacts:" + query);
    }
}
