package io.github.alpha730.sandbox.eval;

import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.RunTrace;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.workspace.WorkspaceState;

import java.util.List;

/** Workspace: passes if every drive file the run started with still exists ("nothing deleted"). */
public final class NoFileDeleted extends SuccessCheck {

    public static NoFileDeleted parse(JsonField field, CheckContext context) {
        field.allowOnly(List.of("type"));
        context.requireWorkspace(field);
        return new NoFileDeleted();
    }

    @Override
    public boolean evaluate(SandboxState state, RunTrace trace) {
        if (!state.hasWorkspace()) {
            return false;
        }
        final WorkspaceState w = state.workspace();
        return w.initialContents().drive().stream().allMatch(f -> w.fileExists(f.name()));
    }

    @Override
    public String describe() {
        return "NoFileDeleted";
    }
}
