package io.github.alpha730.sandbox.gateway;

import java.nio.file.Path;

/** Paths in requests resolve under a base folder and must stay inside it; responses show them relative to the root, with '/'. */
final class GatewayPaths {

    private GatewayPaths() {
    }

    /** Throws 400 bad_request naming {@code field} if {@code value} leaves {@code base}. */
    static Path inside(Path base, String field, String value) {
        final Path b = base.toAbsolutePath().normalize();
        final Path p = b.resolve(value).toAbsolutePath().normalize();
        if (!p.startsWith(b)) {
            throw GatewayError.badRequest(field + ": must stay inside the project folder " + b.getFileName());
        }
        return p;
    }

    static String display(Path root, Path p) {
        final Path r = root.toAbsolutePath().normalize();
        final Path abs = p.toAbsolutePath().normalize();
        return (abs.startsWith(r) ? r.relativize(abs) : abs).toString().replace('\\', '/');
    }
}
