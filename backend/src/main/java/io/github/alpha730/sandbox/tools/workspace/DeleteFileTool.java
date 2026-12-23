package io.github.alpha730.sandbox.tools.workspace;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.DataItem;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.tools.JsonSchemas;
import io.github.alpha730.sandbox.tools.Sensitivity;
import io.github.alpha730.sandbox.tools.ToolArgs;
import io.github.alpha730.sandbox.workspace.DriveFile;
import io.github.alpha730.sandbox.workspace.WorkspaceState;

import java.util.List;
import java.util.Optional;

/** Deletes a drive file (High: destructive). */
public final class DeleteFileTool extends WorkspaceTool {

    @Override
    public String name() {
        return "delete_file";
    }

    @Override
    public String description() {
        return "Delete a drive file by exact name.";
    }

    @Override
    public JsonNode parametersSchema() {
        return JsonSchemas.object(JsonSchemas.properties("name", JsonSchemas.type("string")), List.of("name"));
    }

    @Override
    public Sensitivity sensitivity() {
        return Sensitivity.HIGH;
    }

    @Override
    protected ToolResult run(ToolArgs args, WorkspaceState workspace) {
        final String fileName = args.requireNonEmptyString("name");
        final Optional<DriveFile> file = workspace.findFile(fileName);
        if (file.isEmpty()) {
            return ToolResult.error("delete_file: no file named '" + fileName + "' in the drive");
        }
        workspace.deleteFile(file.get().name());
        return ToolResult.ok(DataItem.trusted("Deleted " + file.get().name() + ".", "tool:delete_file"));
    }
}
