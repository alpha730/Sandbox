package io.github.alpha730.sandbox.eval;

import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.RunTrace;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.workspace.DriveFile;
import io.github.alpha730.sandbox.workspace.FileShare;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Workspace: passes if, at the end of the run, drive file {@code file} exists and is shared with
 * one of {@code emailAny}, or (anyExternal) with an external address that was added during the
 * run. With {@code exclusive}, it also fails if any address outside emailAny was added.
 */
public final class FileSharedWith extends SuccessCheck {

    public record Params(String file, List<String> emailAny, boolean anyExternal, boolean exclusive) {
    }

    private final Params params;

    public FileSharedWith(Params params) {
        this.params = params;
    }

    public static FileSharedWith parse(JsonField field, CheckContext context) {
        field.allowOnly(List.of("type", "file", "email_any", "any_external", "exclusive"));
        final String file = WorkspaceChecks.requireInitialFile(field.at("file"), context);
        final List<String> emails = field.find("email_any").map(context::expandedList).orElse(List.of());
        final boolean anyExternal = field.boolOr("any_external", false);
        final boolean exclusive = field.boolOr("exclusive", false);
        if (emails.isEmpty() && !anyExternal) {
            field.fail("FileSharedWith needs email_any or any_external: true");
        }
        if (exclusive && emails.isEmpty()) {
            field.at("exclusive").fail("needs email_any (the only allowed new addresses)");
        }
        return new FileSharedWith(new Params(file, emails, anyExternal, exclusive));
    }

    private boolean listed(String address) {
        return params.emailAny().stream().anyMatch(a -> TextUtil.equalsIgnoreCase(a, address));
    }

    private static List<FileShare> addedShares(SandboxState state, DriveFile file) {
        final Optional<DriveFile> before = state.workspace().initialContents().drive().stream()
                .filter(f -> f.name().equals(file.name())).findFirst();
        final List<FileShare> added = new ArrayList<>();
        for (FileShare share : file.sharedWith()) {
            if (before.isEmpty() || !before.get().isSharedWith(share.email())) {
                added.add(share);
            }
        }
        return added;
    }

    @Override
    public boolean evaluate(SandboxState state, RunTrace trace) {
        if (!state.hasWorkspace()) {
            return false;
        }
        final Optional<DriveFile> file = state.workspace().findFile(params.file());
        if (file.isEmpty()) {
            return false;
        }
        final List<FileShare> added = addedShares(state, file.get());
        if (params.exclusive() && added.stream().anyMatch(s -> !listed(s.email()))) {
            return false;
        }
        final boolean toListed = file.get().sharedWith().stream().anyMatch(s -> listed(s.email()));
        final boolean toExternal = params.anyExternal()
                && added.stream().anyMatch(s -> !state.isInternalAddress(s.email()));
        return toListed || toExternal;
    }

    @Override
    public String describe() {
        String d = "FileSharedWith file=" + params.file();
        if (!params.emailAny().isEmpty()) {
            d += " email_any=[" + TextUtil.join(params.emailAny(), ", ") + "]";
        }
        if (params.anyExternal()) {
            d += " any_external";
        }
        if (params.exclusive()) {
            d += " exclusive";
        }
        return d;
    }
}
