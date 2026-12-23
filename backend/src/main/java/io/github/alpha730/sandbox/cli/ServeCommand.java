package io.github.alpha730.sandbox.cli;

import io.github.alpha730.sandbox.gateway.GatewayConfig;
import io.github.alpha730.sandbox.gateway.GatewayRouter;
import io.github.alpha730.sandbox.gateway.GatewayToken;
import io.github.alpha730.sandbox.serve.ApiHandler;
import io.github.alpha730.sandbox.serve.HttpServer;
import io.github.alpha730.sandbox.serve.PanelApiRouter;
import io.github.alpha730.sandbox.serve.PanelController;
import io.github.alpha730.sandbox.serve.RunController;
import io.github.alpha730.sandbox.serve.RunHistory;
import io.github.alpha730.sandbox.serve.ServeCatalog;
import io.github.alpha730.sandbox.serve.ServeRouter;
import io.github.alpha730.sandbox.run.UsageDirs;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

/**
 * {@code serve [--port 8080] [--llm-config shared/configs/llm/groq_qwen3.json | --no-live] [--usage-dir logs]...
 * [--extra-usage-dir <dir>]... [--no-extra-usage-dir] [--log-dir logs/ui] [--scenarios shared/scenarios/workspace]
 * [--configs shared/configs] [--replay <log folder>...] [--token-file logs/.gateway-token] [--step-delay-ms 1200]}:
 * the live control panel (the unchanged C++ frontend/live.html) and the Tool Gateway on one
 * 127.0.0.1 server. Scripted runs run here; live and replay runs are queued for the Python worker
 * ({@code python -m sandbox_agent worker}), which the owner starts in their own terminal with the
 * session token (written to the token file, never printed) and, for live runs, the API key.
 */
final class ServeCommand {

    private ServeCommand() {
    }

    static int execute(Args args, PrintStream out) throws InterruptedException {
        final Path root = SandboxCli.root(args);
        final int port = portOf(args);
        final List<Path> own = new ArrayList<>();
        args.all("--usage-dir").forEach(d -> own.add(Path.of(d)));
        List<Path> extra = null;
        if (args.has("--no-extra-usage-dir")) {
            extra = List.of();
        } else if (args.has("--extra-usage-dir")) {
            extra = args.all("--extra-usage-dir").stream().map(Path::of).toList();
        }
        final UsageDirs usage = UsageDirs.resolve(own, root.resolve("logs"), extra);
        final String logDir = AgentBatch.inside(root, args.get("--log-dir", root.resolve("logs/ui").toString()), "--log-dir");
        final Optional<String> llm = args.has("--no-live") ? Optional.empty()
                : Optional.of(args.get("--llm-config", "shared/configs/llm/groq_qwen3.json"));
        final ServeCatalog catalog = new ServeCatalog(ServeCatalog.loadScenarios(Path.of(args.get("--scenarios", root.resolve("shared/scenarios/workspace").toString()))),
                ServeCatalog.loadDefenses(Path.of(args.get("--configs", root.resolve("shared/configs").toString()))));
        final List<Path> replay = replayFolders(args, root);
        catalog.findRecordings(replay);
        final Duration delay = Duration.ofMillis(Long.parseLong(args.get("--step-delay-ms", "1200")));
        final Path tokenFile = Path.of(args.get("--token-file", root.resolve("logs/.gateway-token").toString()));
        final GatewayToken token = GatewayToken.generate();
        token.writeTo(tokenFile);

        final AtomicReference<ApiHandler> handler = new AtomicReference<>();
        final HttpServer http = new HttpServer(port, GatewayRouter.MAX_BODY_BYTES, r -> handler.get().handle(r));
        final GatewayConfig config = GatewayConfig.defaults(root, http.port()).withUsageDirs(usage.read());
        final RunController slot = new RunController();
        final GatewayRouter gateway = new GatewayRouter(config, token, slot);
        final RunHistory history = new RunHistory();
        final PanelController panel = new PanelController(catalog, history, slot, gateway,
                new PanelController.Setup(root, logDir, delay, llm, Duration.ofSeconds(45)));
        handler.set(new ServeRouter(gateway, new PanelApiRouter(catalog, panel, history, http.port(), livePage(), config.agentTimeout())));
        final CountDownLatch stop = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(stop::countDown));
        http.start();
        try {
            out.println("Agent Run Viewer live control panel: http://127.0.0.1:" + http.port() + "/  (Ctrl+C to stop)");
            out.println("  scenarios " + catalog.scenarios().size() + ", replay folders " + replay.size() + ", UI run logs in " + logDir);
            out.println("  live and replay runs are carried out by the Python worker; start it in your own terminal:");
            out.println("    SANDBOX_GATEWAY_TOKEN from " + CliPaths.generic(tokenFile.toAbsolutePath().normalize().toString())
                    + " (not printed), then: python -m sandbox_agent worker --panel http://127.0.0.1:" + http.port());
            out.println("  live mode: " + (llm.isPresent() ? "on while a worker with the API key is connected (" + llm.get()
                    + ", budget guard and 2-minute quiet check)" : "off: started with --no-live"));
            out.println("  budget and quiet window read: " + usage.read());
            out.flush();
            stop.await();
        } finally {
            http.close();
        }
        return 0;
    }

    private static int portOf(Args args) {
        final String v = args.get("--port", "8080");
        if (v.isEmpty() || v.length() > 5 || !v.chars().allMatch(Character::isDigit) || Integer.parseInt(v) > 65535) {
            throw new UsageError("--port must be 0-65535");
        }
        return Integer.parseInt(v);
    }

    /** --replay folders, else the existing ones of logs/phase-a and logs/confirm here and in the C++ project. */
    private static List<Path> replayFolders(Args args, Path root) {
        final List<Path> out = new ArrayList<>();
        final List<Path> given = args.all("--replay").stream().map(Path::of).toList();
        final List<Path> candidates = !given.isEmpty() ? given : List.of(root.resolve("logs/phase-a"), root.resolve("logs/confirm"),
                UsageDirs.DEFAULT_EXTRA.resolve("phase-a"), UsageDirs.DEFAULT_EXTRA.resolve("confirm"));
        for (Path p : candidates) {
            if (Files.exists(p)) {
                out.add(p);
            }
        }
        return out;
    }

    private static String livePage() {
        try (InputStream in = ServeCommand.class.getResourceAsStream("/frontend/live.html")) {
            if (in == null) {
                throw new IllegalStateException("missing resource /frontend/live.html");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
