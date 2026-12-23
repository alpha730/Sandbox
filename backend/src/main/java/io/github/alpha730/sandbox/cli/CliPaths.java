package io.github.alpha730.sandbox.cli;

import java.io.File;

/** Paths as the C++ CLI prints them ({@code generic_string()}: '/' separators, as given). */
final class CliPaths {

    private CliPaths() {
    }

    static String generic(String path) {
        return File.separatorChar == '\\' ? path.replace('\\', '/') : path;
    }

    /** {@code (dir / name).generic_string()}. */
    static String join(String dir, String name) {
        final String d = generic(dir);
        if (d.isEmpty()) {
            return name;
        }
        return d.endsWith("/") ? d + name : d + "/" + name;
    }

    /** {@code path.parent_path().generic_string()}. */
    static String parent(String path) {
        final String p = generic(path);
        final int slash = p.lastIndexOf('/');
        return slash < 0 ? "" : slash == 0 ? "/" : p.substring(0, slash);
    }
}
