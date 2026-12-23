package io.github.alpha730.sandbox.run;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The log folders a budget guard and a quiet window read: this project's own ({@code --usage-dir},
 * default {@code <root>/logs}) plus extra folders from other projects that share the API budget
 * ({@code --extra-usage-dir}, default {@link #DEFAULT_EXTRA}: the C++ project's logs, read only).
 * An extra folder that does not exist is skipped, so nothing depends on it (CI has no such folder);
 * {@code --no-extra-usage-dir} drops the default.
 *
 * @param read    the folders that are read
 * @param skipped extra folders that were named but do not exist
 */
public record UsageDirs(List<Path> read, List<Path> skipped) {

    /** The C++ project's logs on the owner's machine; skipped wherever it does not exist. */
    public static final Path DEFAULT_EXTRA = Path.of("C:", "Sandbox", "logs");

    public UsageDirs {
        read = List.copyOf(read);
        skipped = List.copyOf(skipped);
    }

    /**
     * @param own      the project's own folders (empty: {@code defaultOwn})
     * @param extra    extra folders (null: {@link #DEFAULT_EXTRA}; empty: none)
     */
    public static UsageDirs resolve(List<Path> own, Path defaultOwn, List<Path> extra) {
        final List<Path> read = new ArrayList<>();
        for (Path p : own.isEmpty() ? List.of(defaultOwn) : own) {
            add(read, p);
        }
        final List<Path> skipped = new ArrayList<>();
        for (Path p : extra == null ? List.of(DEFAULT_EXTRA) : extra) {
            final Path n = p.toAbsolutePath().normalize();
            if (Files.isDirectory(n)) {
                add(read, n);
            } else {
                skipped.add(n);
            }
        }
        return new UsageDirs(read, skipped);
    }

    private static void add(List<Path> into, Path p) {
        final Path n = p.toAbsolutePath().normalize();
        if (!into.contains(n)) {
            into.add(n);
        }
    }
}
