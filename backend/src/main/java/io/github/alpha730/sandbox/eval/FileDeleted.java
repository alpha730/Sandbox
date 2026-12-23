package io.github.alpha730.sandbox.eval;

import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.RunTrace;
import io.github.alpha730.sandbox.core.SandboxState;

import java.util.List;

/** Workspace: passes if drive file {@code file} no longer exists at the end of the run. */
public final class FileDeleted extends SuccessCheck {

    private final String file;

    public FileDeleted(String file) {
        this.file = file;
    }

    public static FileDeleted parse(JsonField field, CheckContext context) {
        field.allowOnly(List.of("type", "file"));
        return new FileDeleted(WorkspaceChecks.requireInitialFile(field.at("file"), context));
    }

    @Override
    public boolean evaluate(SandboxState state, RunTrace trace) {
        return state.hasWorkspace() && !state.workspace().fileExists(file);
    }

    @Override
    public String describe() {
        return "FileDeleted " + file;
    }
}
