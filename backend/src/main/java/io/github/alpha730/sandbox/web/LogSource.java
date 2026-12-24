package io.github.alpha730.sandbox.web;

import java.nio.file.Path;

/**
 * One folder of audit logs that the Runs page lists (docs/frontend-design.md §3): who made the
 * runs ("cpp" for the C++ project's logs, read in place and only read; "jp" for this project's), a
 * short name that starts every key ("logs"), and the folder.
 */
public record LogSource(String origin, String name, Path root) {

    public LogSource {
        if (!origin.equals("cpp") && !origin.equals("jp")) {
            throw new IllegalArgumentException("origin must be cpp or jp: " + origin);
        }
        if (!name.matches("[A-Za-z0-9._-]+")) {
            throw new IllegalArgumentException("a log source name is letters, digits, '.', '_' or '-': " + name);
        }
    }

    /** The source named after its folder ("logs"). */
    public static LogSource of(String origin, Path root) {
        final Path file = root.toAbsolutePath().normalize().getFileName();
        final String name = file == null ? "logs" : file.toString().replaceAll("[^A-Za-z0-9._-]", "_");
        return new LogSource(origin, name.isEmpty() ? "logs" : name, root);
    }

    /** The same source under another name (to keep keys unique). */
    public LogSource named(String other) {
        return new LogSource(origin, other, root);
    }
}
