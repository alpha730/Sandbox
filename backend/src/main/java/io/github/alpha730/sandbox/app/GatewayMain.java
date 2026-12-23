package io.github.alpha730.sandbox.app;

import io.github.alpha730.sandbox.gateway.GatewayConfig;
import io.github.alpha730.sandbox.gateway.GatewayServer;
import io.github.alpha730.sandbox.gateway.GatewayToken;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;

/**
 * Starts the Tool Gateway on 127.0.0.1 (design §4):
 * {@code gradlew run --args="[--port 8090] [--root <project>] [--agent-timeout-s 900]"}.
 * A fresh session token is written to {@code <root>/logs/.gateway-token}; only that path is printed
 * (pass the token to the agent as SANDBOX_GATEWAY_TOKEN). Runs until Ctrl+C. Never reads an API key.
 */
public final class GatewayMain {

    private GatewayMain() {
    }

    public static void main(String[] args) throws InterruptedException {
        int port = 8090;
        Path root = Files.isDirectory(Path.of("shared")) ? Path.of(".") : Path.of("..");
        long timeoutS = GatewayConfig.DEFAULT_AGENT_TIMEOUT.toSeconds();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--port" -> port = Integer.parseInt(value(args, ++i, "--port"));
                case "--root" -> root = Path.of(value(args, ++i, "--root"));
                case "--agent-timeout-s" -> timeoutS = Long.parseLong(value(args, ++i, "--agent-timeout-s"));
                default -> {
                    System.err.println("usage: GatewayMain [--port 8090] [--root <project folder>] [--agent-timeout-s 900]");
                    System.exit(2);
                }
            }
        }
        if (!Files.isDirectory(root.resolve("shared").resolve("scenarios"))) {
            System.err.println("not a project folder (no shared/scenarios): " + root.toAbsolutePath().normalize());
            System.exit(2);
        }
        final GatewayConfig config = GatewayConfig.defaults(root, port).withAgentTimeout(Duration.ofSeconds(timeoutS));
        final GatewayToken token = GatewayToken.generate();
        final Path tokenFile = config.root().resolve("logs").resolve(".gateway-token");
        token.writeTo(tokenFile);
        final CountDownLatch stop = new CountDownLatch(1);
        try (GatewayServer server = new GatewayServer(config, token)) {
            Runtime.getRuntime().addShutdownHook(new Thread(stop::countDown));
            System.out.println("Tool Gateway on http://127.0.0.1:" + server.port() + "/gateway/v1 (protocol 1)");
            System.out.println("session token written to " + tokenFile + " (pass it as SANDBOX_GATEWAY_TOKEN; it is not printed)");
            stop.await();
        }
    }

    private static String value(String[] args, int i, String flag) {
        if (i >= args.length) {
            System.err.println(flag + " needs a value");
            System.exit(2);
        }
        return args[i];
    }
}
