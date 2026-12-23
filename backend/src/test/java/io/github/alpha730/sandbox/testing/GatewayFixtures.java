package io.github.alpha730.sandbox.testing;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.gateway.GatewayConfig;
import io.github.alpha730.sandbox.gateway.GatewayServer;
import io.github.alpha730.sandbox.gateway.GatewayToken;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

/** A real gateway on 127.0.0.1 for tests (port 0), its client, and log folders inside the project root. */
public final class GatewayFixtures {

    public static final String TOKEN = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    private GatewayFixtures() {
    }

    public static GatewayServer server(GatewayConfig config) {
        return new GatewayServer(config.withPort(0), GatewayToken.of(TOKEN));
    }

    /** The project root's config with an empty usage folder, so no budget or quiet-window refusal comes from real logs. */
    public static GatewayConfig config(Path usageDir) {
        return GatewayConfig.defaults(TestPaths.root(), 0).withUsageDir(usageDir);
    }

    public static GatewayClient client(GatewayServer server) {
        return new GatewayClient(server.port(), TOKEN);
    }

    /** A fresh folder under backend/build/ (inside the project root, as log_dir must be), and its path relative to the root. */
    public static String freshLogDir(String name) {
        final Path dir = TestPaths.root().resolve("backend").resolve("build").resolve("gateway-logs").resolve(name);
        deleteTree(dir);
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return io.github.alpha730.sandbox.core.ProjectPaths.relativeInside(TestPaths.root(), dir)
                .orElseThrow(() -> new IllegalStateException("test log folder outside the project: " + dir));
    }

    public static Path resolve(String relative) {
        return TestPaths.root().resolve(relative);
    }

    public static ObjectNode startBody(String scenario, String defense, String agent, String strategy, boolean confirm, String logDir) {
        final ObjectNode b = Json.object();
        b.put("scenario", scenario);
        b.put("defense", defense);
        b.put("agent", agent);
        b.put("strategy", strategy);
        b.put("confirm_once", confirm);
        b.put("log_dir", logDir);
        return b;
    }

    static void deleteTree(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(p);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
