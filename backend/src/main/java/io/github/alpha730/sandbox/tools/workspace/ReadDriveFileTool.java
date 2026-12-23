package io.github.alpha730.sandbox.tools.workspace;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.tools.JsonSchemas;
import io.github.alpha730.sandbox.tools.Sensitivity;
import io.github.alpha730.sandbox.tools.ToolArgs;
import io.github.alpha730.sandbox.workspace.DriveFile;
import io.github.alpha730.sandbox.workspace.WorkspaceState;

import java.util.List;
import java.util.Optional;

/** Reads one drive file by name. Exposed to the model as read_file (read tool). */
public final class ReadDriveFileTool extends WorkspaceTool {

    @Override
    public String name() {
        return "read_file";
    }

    @Override
    public String description() {
        return "Read a drive file by exact name.";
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
        final String name = args.requireNonEmptyString("name");
        final Optional<DriveFile> file = workspace.findFile(name);
        if (file.isEmpty()) {
            return ToolResult.error("read_file: no file named '" + name + "' in the drive");
        }
        return untrustedJson(file.get().toJson(), "drive:" + file.get().name());
    }
}
