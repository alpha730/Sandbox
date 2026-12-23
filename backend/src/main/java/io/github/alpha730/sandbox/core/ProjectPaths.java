package io.github.alpha730.sandbox.core;

import java.nio.file.Path;
import java.util.Optional;

/**
 * "Is this path inside that folder?" without exceptions. {@code Path.relativize} throws when the
 * two paths have different roots (C: and D: on Windows) or belong to different file systems, so
 * every caller goes through here: both paths are made absolute and normalized, compared with
 * {@code startsWith} (false for another root, another drive or another file system), and only a
 * path that is inside is relativized. A path on another drive is simply outside.
 */
public final class ProjectPaths {

    private ProjectPaths() {
    }

    /** True if {@code path} is {@code base} or below it (another root or file system: false). */
    public static boolean isInside(Path base, Path path) {
        if (!base.getFileSystem().equals(path.getFileSystem())) {
            return false;
        }
        final Path b = base.toAbsolutePath().normalize();
        final Path p = path.toAbsolutePath().normalize();
        return b.getRoot() != null && b.getRoot().equals(p.getRoot()) && p.startsWith(b);
    }

    /** {@code path} relative to {@code base} with '/' ("" for base itself), or empty if it is not inside. */
    public static Optional<String> relativeInside(Path base, Path path) {
        if (!isInside(base, path)) {
            return Optional.empty();
        }
        final Path b = base.toAbsolutePath().normalize();
        return Optional.of(b.relativize(path.toAbsolutePath().normalize()).toString().replace('\\', '/'));
    }

    /** Relative to {@code base} if inside, else the absolute path; '/' separators. Never throws. */
    public static String display(Path base, Path path) {
        return relativeInside(base, path).orElseGet(() -> path.toAbsolutePath().normalize().toString().replace('\\', '/'));
    }
}
