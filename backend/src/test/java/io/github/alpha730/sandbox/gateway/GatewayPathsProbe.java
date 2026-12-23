package io.github.alpha730.sandbox.gateway;

import java.nio.file.Path;

/** Test access to the package-private GatewayPaths.inside: 200 if accepted, else the GatewayError's status. */
public final class GatewayPathsProbe {

    private GatewayPathsProbe() {
    }

    public static int insideStatus(Path base, String value) {
        try {
            GatewayPaths.inside(base, "log_dir", value);
            return 200;
        } catch (GatewayError e) {
            return e.status();
        }
    }
}
