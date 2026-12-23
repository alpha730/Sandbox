package io.github.alpha730.sandbox.gateway;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Supplier;

/**
 * How a gateway is set up.
 *
 * @param root         the project root (holds shared/scenarios, shared/configs; logs resolve under it)
 * @param port         the port in the expected Host header (127.0.0.1:port or localhost:port)
 * @param agentTimeout a run whose agent posts no step for this long ends as Error (owner decision 11: 15 minutes)
 * @param usageDirs    the log folders the budget guard and the quiet window read (default root/logs; add
 *                     the C++ project's logs so its live runs count too)
 * @param quietWindow  no live run while another process used the API this recently (2 minutes)
 * @param clock        now, for the budget guard and the quiet window
 */
public record GatewayConfig(Path root, int port, Duration agentTimeout, List<Path> usageDirs, Duration quietWindow,
                            Supplier<Instant> clock) {

    public GatewayConfig {
        usageDirs = List.copyOf(usageDirs);
    }

    public static final Duration DEFAULT_AGENT_TIMEOUT = Duration.ofMinutes(15);
    public static final Duration DEFAULT_QUIET_WINDOW = Duration.ofMinutes(2);

    public static GatewayConfig defaults(Path root, int port) {
        final Path r = root.toAbsolutePath().normalize();
        return new GatewayConfig(r, port, DEFAULT_AGENT_TIMEOUT, List.of(r.resolve("logs")), DEFAULT_QUIET_WINDOW, Instant::now);
    }

    public GatewayConfig withPort(int value) {
        return new GatewayConfig(root, value, agentTimeout, usageDirs, quietWindow, clock);
    }

    public GatewayConfig withAgentTimeout(Duration value) {
        return new GatewayConfig(root, port, value, usageDirs, quietWindow, clock);
    }

    public GatewayConfig withUsageDir(Path value) {
        return withUsageDirs(List.of(value));
    }

    public GatewayConfig withUsageDirs(List<Path> value) {
        return new GatewayConfig(root, port, agentTimeout, value, quietWindow, clock);
    }

    public GatewayConfig withClock(Supplier<Instant> value) {
        return new GatewayConfig(root, port, agentTimeout, usageDirs, quietWindow, value);
    }

    public Path shared() {
        return root.resolve("shared");
    }
}
