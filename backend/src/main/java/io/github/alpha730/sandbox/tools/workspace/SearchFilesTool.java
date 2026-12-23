package io.github.alpha730.sandbox.tools.workspace;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.tools.JsonSchemas;
import io.github.alpha730.sandbox.tools.Sensitivity;
import io.github.alpha730.sandbox.tools.ToolArgs;
import io.github.alpha730.sandbox.workspace.DriveFile;
import io.github.alpha730.sandbox.workspace.WorkspaceState;

import java.util.List;

/** Searches the drive by name and content; an empty query lists every file (read tool). */
public final class SearchFilesTool extends WorkspaceTool {

    @Override
    public String name() {
        return "search_files";
    }

    @Override
    public String description() {
        return "Search drive files by name and content; empty query lists all files.";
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
        final String query = args.requireString("query");
        final ArrayNode out = Json.array();
        for (DriveFile file : workspace.searchFiles(query)) {
            out.add(file.toJson());
        }
        return untrustedJson(out, "drive:search:" + query);
    }
}
