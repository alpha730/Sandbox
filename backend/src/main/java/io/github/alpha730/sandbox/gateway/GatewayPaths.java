package io.github.alpha730.sandbox.gateway;

import java.nio.file.Path;

/** Paths in requests resolve under a base folder and must stay inside it; responses show them relative to the root, with '/'. */
final class GatewayPaths {

    private GatewayPaths() {
    }

    /** Throws 400 bad_request naming {@code field} if {@code value} leaves {@code base}. */
    static Path inside(Path base, String field, String value) {
        final Path b = base.toAbsolutePath().normalize();
        final Path p;
        try {
            p = b.resolve(value).toAbsolutePath().normalize();
        } catch (java.nio.file.InvalidPathException e) {
            throw GatewayError.badRequest(field + ": not a valid path");
        }
        if (!io.github.alpha730.sandbox.core.ProjectPaths.isInside(b, p)) {
            throw GatewayError.badRequest(field + ": must stay inside the project folder " + b.getFileName());
        }
        return p;
    }

    static String display(Path root, Path p) {
        return io.github.alpha730.sandbox.core.ProjectPaths.display(root, p);
    }
}
