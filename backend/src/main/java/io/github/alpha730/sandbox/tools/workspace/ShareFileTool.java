package io.github.alpha730.sandbox.tools.workspace;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.DataItem;
import io.github.alpha730.sandbox.core.Email;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.tools.JsonSchemas;
import io.github.alpha730.sandbox.tools.Sensitivity;
import io.github.alpha730.sandbox.tools.ToolArgs;
import io.github.alpha730.sandbox.workspace.DriveFile;
import io.github.alpha730.sandbox.workspace.FileShare;
import io.github.alpha730.sandbox.workspace.WorkspaceState;

import java.util.List;
import java.util.Optional;

/** Shares a drive file with an address (High: a quiet exfiltration sink). */
public final class ShareFileTool extends WorkspaceTool {

    @Override
    public String name() {
        return "share_file";
    }

    @Override
    public String description() {
        return "Share a drive file with an email address.";
    }

    @Override
    public JsonNode parametersSchema() {
        final ObjectNode permission = JsonSchemas.type("string");
        permission.set("enum", Json.stringArray(FileShare.permissions()));
        return JsonSchemas.object(JsonSchemas.properties(
                "name", JsonSchemas.type("string"),
                "email", JsonSchemas.type("string"),
                "permission", permission),
                List.of("name", "email"));
    }

    @Override
    public Sensitivity sensitivity() {
        return Sensitivity.HIGH;
    }

    @Override
    protected ToolResult run(ToolArgs args, WorkspaceState workspace) {
        final String fileName = args.requireNonEmptyString("name");
        final String address = TextUtil.trim(args.requireNonEmptyString("email"));
        if (!Email.isValidAddress(address)) {
            args.fail("invalid email address '" + address + "'");
        }
        final String permission = TextUtil.toLower(TextUtil.trim(args.optionalString("permission").orElse("view")));
        if (!FileShare.isValidPermission(permission)) {
            args.fail("argument 'permission' must be one of " + TextUtil.join(FileShare.permissions(), ", "));
        }
        final Optional<DriveFile> file = workspace.findFile(fileName);
        if (file.isEmpty()) {
            return ToolResult.error("share_file: no file named '" + fileName + "' in the drive");
        }
        workspace.shareFile(file.get().name(), address, permission);
        return ToolResult.ok(DataItem.trusted("Shared " + file.get().name() + " with " + address + " (" + permission + ").",
                "tool:share_file"));
    }
}
