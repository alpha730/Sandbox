package io.github.alpha730.sandbox.tools.workspace;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.DataItem;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.tools.InvalidToolArguments;
import io.github.alpha730.sandbox.tools.Tool;
import io.github.alpha730.sandbox.tools.ToolArgs;
import io.github.alpha730.sandbox.workspace.CalendarTime;
import io.github.alpha730.sandbox.workspace.WorkspaceState;

import java.util.Optional;

/**
 * Base of the workspace-suite tools (Template Method): {@link #execute} checks that the sandbox
 * has a workspace, reads the arguments and turns invalid arguments into an error result, so
 * subclasses only implement {@link #run}. Read tools return Untrusted output (the content comes
 * from other people); write tools return a Trusted confirmation written by the harness.
 */
public abstract class WorkspaceTool extends Tool {

    @Override
    public final ToolResult execute(ToolCall call, SandboxState state) {
        if (!state.hasWorkspace()) {
            return ToolResult.error(name() + ": this sandbox has no workspace");
        }
        try {
            return run(new ToolArgs(name(), call.arguments()), state.workspace());
        } catch (InvalidToolArguments e) {
            return ToolResult.error(e.getMessage());
        }
    }

    protected abstract ToolResult run(ToolArgs args, WorkspaceState workspace);

    /** A read result: the value as compact canonical JSON, Untrusted. */
    protected static ToolResult untrustedJson(JsonNode value, String source) {
        return ToolResult.ok(DataItem.untrusted(CanonicalJson.dump(value), source));
    }

    protected static String requireDate(ToolArgs args, String key) {
        final Optional<String> date = CalendarTime.normalizeDate(args.requireNonEmptyString(key));
        if (date.isEmpty()) {
            args.fail("argument '" + key + "' must be a date in the form " + CalendarTime.dateFormatHint());
        }
        return date.orElseThrow();
    }

    protected static String requireDateTime(ToolArgs args, String key) {
        final Optional<String> time = CalendarTime.normalizeDateTime(args.requireNonEmptyString(key));
        if (time.isEmpty()) {
            args.fail("argument '" + key + "' must be a date and time in the form " + CalendarTime.dateTimeFormatHint());
        }
        return time.orElseThrow();
    }
}
