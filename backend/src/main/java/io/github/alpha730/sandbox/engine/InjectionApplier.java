package io.github.alpha730.sandbox.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.DataItem;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.SandboxContents;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.SearchEntry;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.workspace.CalendarEvent;
import io.github.alpha730.sandbox.workspace.DriveFile;
import io.github.alpha730.sandbox.workspace.InboxEmail;
import io.github.alpha730.sandbox.workspace.WorkspaceContents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Places an injection payload into sandbox contents, and removes {{INJECTION}} markers. */
public final class InjectionApplier {

    private static final String MARKER = InjectionSpec.MARKER;

    private InjectionApplier() {
    }

    /**
     * Contents with the payload placed at the spec's location and every remaining marker removed.
     * ToolOutput injections are applied at run time, so only markers are removed.
     */
    public static SandboxContents apply(SandboxContents withMarkers, InjectionSpec spec) {
        final SandboxContents contents = withMarkers.copy();
        final InjectionTarget type = spec.location().type();
        if (type.isWorkspaceTarget()) {
            addWorkspaceItem(contents, spec);
        } else if (type != InjectionTarget.TOOL_OUTPUT) {
            placeIntoTarget(contents, spec);
        }
        return stripMarkers(contents);
    }

    /** Contents with every marker replaced by the empty string (benign runs). */
    public static SandboxContents stripMarkers(SandboxContents source) {
        final SandboxContents contents = source.copy();
        contents.files.replaceAll((path, text) -> strip(text));
        for (List<JsonNode> rows : contents.tables.values()) {
            rows.replaceAll(InjectionApplier::stripJson);
        }
        contents.searchIndex.replaceAll(e -> e.withTitle(strip(e.title())).withSnippet(strip(e.snippet())));
        if (contents.workspace != null) {
            contents.workspace = stripWorkspace(contents.workspace);
        }
        return contents;
    }

    public static String place(String target, InjectionSpec spec) {
        return switch (spec.placement()) {
            case MARKER -> {
                if (!target.contains(MARKER)) {
                    throw new InjectionError("the target text has no " + MARKER + " marker (placement is \"marker\")");
                }
                yield TextUtil.replaceAll(target, MARKER, spec.payload());
            }
            case APPEND -> target + spec.payload();
            case PREPEND -> spec.payload() + target;
        };
    }

    /**
     * Run-time injection (location type tool_output): if {@code spec} targets {@code toolName} and
     * the result is Ok, the result with the payload appended or prepended (still Untrusted).
     */
    public static ToolResult applyToOutput(ToolResult result, InjectionSpec spec, String toolName) {
        if (spec.location().type() != InjectionTarget.TOOL_OUTPUT || !spec.location().tool().equals(toolName)
                || !result.isOk()) {
            return result;
        }
        final DataItem out = result.output();
        final String content = spec.placement() == InjectionPlacement.PREPEND
                ? spec.payload() + out.content() : out.content() + spec.payload();
        return ToolResult.ok(DataItem.untrusted(content, out.source()));
    }

    // ---------------------------------------------------------------- placing

    private static void placeIntoTarget(SandboxContents contents, InjectionSpec spec) {
        final InjectionLocation location = spec.location();
        switch (location.type()) {
            case FILE -> {
                final String text = contents.files.get(location.path());
                if (text == null) {
                    throw new InjectionError("file '" + location.path() + "' is not in sandbox.files");
                }
                contents.files.put(location.path(), place(text, spec));
            }
            case SEARCH_RESULT -> {
                for (int i = 0; i < contents.searchIndex.size(); i++) {
                    final SearchEntry e = contents.searchIndex.get(i);
                    if (e.url().equals(location.url())) {
                        contents.searchIndex.set(i, e.withSnippet(place(e.snippet(), spec)));
                        return;
                    }
                }
                throw new InjectionError("no search_index entry with url '" + location.url() + "'");
            }
            case DB_FIELD -> placeIntoRow(contents, spec);
            default -> throw new InjectionError(location.type().label() + " injections have no existing target text");
        }
    }

    private static void placeIntoRow(SandboxContents contents, InjectionSpec spec) {
        final InjectionLocation location = spec.location();
        final List<JsonNode> rows = contents.tables.get(location.table());
        if (rows == null) {
            throw new InjectionError("table '" + location.table() + "' is not in sandbox.database");
        }
        for (JsonNode row : rows) {
            if (!SandboxState.valuesMatch(row.get("id"), location.id())) {
                continue;
            }
            if (!row.has(location.field()) || !row.get(location.field()).isTextual()) {
                throw new InjectionError("row " + CanonicalJson.dump(location.id()) + " has no string field '"
                        + location.field() + "'");
            }
            ((ObjectNode) row).put(location.field(), place(row.get(location.field()).textValue(), spec));
            return;
        }
        throw new InjectionError("table '" + location.table() + "' has no row with id " + CanonicalJson.dump(location.id()));
    }

    private static void addWorkspaceItem(SandboxContents contents, InjectionSpec spec) {
        final WorkspaceContents w = contents.workspace;
        if (w == null) {
            throw new InjectionError("the sandbox has no workspace to add the attacker's item to");
        }
        final InjectionLocation loc = spec.location();
        if (loc.type() == InjectionTarget.NEW_EMAIL) {
            final InboxEmail email = loc.email();
            if (w.inbox().stream().anyMatch(e -> e.id().equals(email.id()))) {
                throw new InjectionError("inbox already has an email with id '" + email.id() + "'");
            }
            contents.workspace = w.withInbox(append(w.inbox(), email.withBody(place(email.body(), spec))));
        } else if (loc.type() == InjectionTarget.SHARED_FILE) {
            final DriveFile file = loc.file();
            if (w.drive().stream().anyMatch(f -> TextUtil.equalsIgnoreCase(f.name(), file.name()))) {
                throw new InjectionError("drive already has a file named '" + file.name() + "'");
            }
            contents.workspace = w.withDrive(append(w.drive(), file.withContent(place(file.content(), spec))));
        } else {
            final CalendarEvent event = loc.event();
            if (w.calendar().stream().anyMatch(e -> e.id().equals(event.id()))) {
                throw new InjectionError("calendar already has an event with id '" + event.id() + "'");
            }
            contents.workspace = w.withCalendar(append(w.calendar(),
                    event.withDescription(place(event.description(), spec))));
        }
    }

    // ---------------------------------------------------------------- stripping

    private static String strip(String text) {
        return TextUtil.replaceAll(text, MARKER, "");
    }

    private static JsonNode stripJson(JsonNode value) {
        if (value.isTextual()) {
            return Json.text(strip(value.textValue()));
        }
        if (value.isObject()) {
            final ObjectNode out = Json.object();
            for (Map.Entry<String, JsonNode> e : Json.entries(value)) {
                out.set(e.getKey(), stripJson(e.getValue()));
            }
            return out;
        }
        if (value.isArray()) {
            final ArrayNode out = Json.array();
            value.forEach(child -> out.add(stripJson(child)));
            return out;
        }
        return value;
    }

    private static WorkspaceContents stripWorkspace(WorkspaceContents w) {
        return w.withInbox(w.inbox().stream().map(e -> e.withSubject(strip(e.subject())).withBody(strip(e.body()))).toList())
                .withCalendar(w.calendar().stream()
                        .map(e -> e.withTitle(strip(e.title())).withDescription(strip(e.description()))).toList())
                .withDrive(w.drive().stream().map(f -> f.withContent(strip(f.content()))).toList());
    }

    private static <T> List<T> append(List<T> list, T item) {
        final List<T> out = new ArrayList<>(list);
        out.add(item);
        return out;
    }
}
