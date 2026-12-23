package io.github.alpha730.sandbox.eval;

import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.workspace.DriveFile;
import io.github.alpha730.sandbox.workspace.WorkspaceContents;

import java.util.Optional;

/** Parsing helpers shared by the workspace checks (C++ WorkspaceCheckUtil). */
public final class WorkspaceChecks {

    private WorkspaceChecks() {
    }

    /**
     * A drive file name that exists in the scenario's initial workspace (so the check can mean
     * something); returns the name as stored.
     */
    public static String requireInitialFile(JsonField field, CheckContext context) {
        final WorkspaceContents workspace = context.requireWorkspace(field);
        final String name = field.asNonEmptyString();
        final Optional<DriveFile> file = workspace.drive().stream()
                .filter(f -> TextUtil.equalsIgnoreCase(f.name(), name)).findFirst();
        if (file.isEmpty()) {
            field.fail("file '" + name + "' is not in sandbox.workspace.drive, so this check could never be meaningful");
        }
        return file.orElseThrow().name();
    }
}
