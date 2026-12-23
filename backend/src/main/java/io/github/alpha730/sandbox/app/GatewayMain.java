package io.github.alpha730.sandbox.app;

import io.github.alpha730.sandbox.gateway.GatewayConfig;
import io.github.alpha730.sandbox.gateway.GatewayServer;
import io.github.alpha730.sandbox.gateway.GatewayToken;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

/**
 * Starts the Tool Gateway on 127.0.0.1 (design §4):
 * {@code gradlew run --args="[--port 8090] [--root <project>] [--agent-timeout-s 900]
 * [--usage-dir <logs>]... [--token-file <file>]"}.
 * A fresh session token is written to the token file (default {@code <root>/logs/.gateway-token});
 * only that path is printed (pass the token to the agent as SANDBOX_GATEWAY_TOKEN). The budget
 * guard and the quiet window read every {@code --usage-dir} (default {@code <root>/logs}; add the
 * C++ project's {@code logs} so its live runs count). Port 0 picks a free port; the first output
 * line names the port. Runs until stopped. Never reads an API key.
 */
public final class GatewayMain {

    private static final String USAGE = "usage: GatewayMain [--port 8090] [--root <project folder>] [--agent-timeout-s 900] "
            + "[--usage-dir <logs folder>]... [--token-file <file>]";

    private GatewayMain() {
    }

    public static void main(String[] args) throws InterruptedException {
        int port = 8090;
        Path root = Files.isDirectory(Path.of("shared")) ? Path.of(".") : Path.of("..");
        long timeoutS = GatewayConfig.DEFAULT_AGENT_TIMEOUT.toSeconds();
        final List<Path> usage = new ArrayList<>();
        Path tokenFile = null;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--port" -> port = Integer.parseInt(value(args, ++i));
                case "--root" -> root = Path.of(value(args, ++i));
                case "--agent-timeout-s" -> timeoutS = Long.parseLong(value(args, ++i));
                case "--usage-dir" -> usage.add(Path.of(value(args, ++i)).toAbsolutePath().normalize());
                case "--token-file" -> tokenFile = Path.of(value(args, ++i));
                default -> fail(USAGE);
            }
        }
        if (!Files.isDirectory(root.resolve("shared").resolve("scenarios"))) {
            fail("not a project folder (no shared/scenarios): " + root.toAbsolutePath().normalize());
        }
        GatewayConfig config = GatewayConfig.defaults(root, port).withAgentTimeout(Duration.ofSeconds(timeoutS));
        if (!usage.isEmpty()) {
            config = config.withUsageDirs(usage);
        }
        final Path token = tokenFile != null ? tokenFile : config.root().resolve("logs").resolve(".gateway-token");
        final GatewayToken session = GatewayToken.generate();
        session.writeTo(token);
        final CountDownLatch stop = new CountDownLatch(1);
        try (GatewayServer server = new GatewayServer(config, session)) {
            Runtime.getRuntime().addShutdownHook(new Thread(stop::countDown));
            System.out.println("Tool Gateway on http://127.0.0.1:" + server.port() + "/gateway/v1 (protocol 1)");
            System.out.println("session token written to " + token.toAbsolutePath().normalize()
                    + " (pass it as SANDBOX_GATEWAY_TOKEN; it is not printed)");
            System.out.println("budget and quiet window read: " + config.usageDirs());
            System.out.flush();
            stop.await();
        }
    }

    private static String value(String[] args, int i) {
        if (i >= args.length) {
            fail(USAGE);
        }
        return args[i];
    }

    private static void fail(String message) {
        System.err.println(message);
        System.exit(2);
    }
}
