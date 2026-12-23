package io.github.alpha730.sandbox.cli;

import io.github.alpha730.sandbox.gateway.GatewayConfig;
import io.github.alpha730.sandbox.gateway.GatewayServer;
import io.github.alpha730.sandbox.gateway.GatewayToken;
import io.github.alpha730.sandbox.run.UsageDirs;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Runs a replay batch the way the port splits the C++ runner (design D6, §8.10): this process
 * starts the Tool Gateway on 127.0.0.1 (a free port, a fresh session token) and the Python agent
 * ({@code python -m sandbox_agent run --strategy replay ...}) drives the runs through it. The
 * child gets the token in SANDBOX_GATEWAY_TOKEN and an environment without any API key variable
 * (removed by name; their values are never read), so a replay can never reach the model API.
 */
final class AgentBatch {

    private AgentBatch() {
    }

    /** Runs the agent CLI with {@code agentArgs} (after {@code run --gateway <url> --root <root>}); returns its exit code. */
    static int run(Path root, List<String> agentArgs, String python) throws InterruptedException {
        final GatewayToken token = GatewayToken.generate();
        final UsageDirs usage = UsageDirs.resolve(List.of(), root.resolve("logs"), null);
        final GatewayConfig config = GatewayConfig.defaults(root, 0).withUsageDirs(usage.read());
        try (GatewayServer server = new GatewayServer(config, token)) {
            final List<String> command = new ArrayList<>(List.of(python, "-m", "sandbox_agent", "run",
                    "--gateway", "http://127.0.0.1:" + server.port() + "/gateway/v1", "--root", root.toString()));
            command.addAll(agentArgs);
            final ProcessBuilder pb = new ProcessBuilder(command).directory(root.toFile()).inheritIO();
            final Map<String, String> env = pb.environment();
            withoutApiKeys(env, root);
            token.exportTo(env);
            env.put("PYTHONPATH", root.resolve("agent").resolve("src").toString());
            env.put("PYTHONIOENCODING", "utf-8");
            final Process p;
            try {
                p = pb.start();
            } catch (IOException e) {
                throw new UsageError("cannot start the Python agent (" + python + "): " + e.getMessage()
                        + "; set up agent/.venv or pass --python <interpreter>");
            }
            return p.waitFor();
        }
    }

    /** The agent's interpreter: --python, else agent/.venv, else python on PATH. */
    static String python(Args args, Path root) {
        if (args.has("--python")) {
            return args.get("--python", "");
        }
        final Path venv = root.resolve("agent").resolve(".venv");
        for (Path p : List.of(venv.resolve("Scripts").resolve("python.exe"), venv.resolve("bin").resolve("python"))) {
            if (Files.isRegularFile(p)) {
                return p.toString();
            }
        }
        return File.separatorChar == '\\' ? "python" : "python3";
    }

    /** Removes every variable that could hold an API key: any *API_KEY* name and every apiKeyEnv of shared/configs/llm. */
    static void withoutApiKeys(Map<String, String> env, Path root) {
        final List<String> names = new ArrayList<>(List.of("GROQ_API_KEY_SANDBOX"));
        final Path llm = root.resolve("shared").resolve("configs").resolve("llm");
        if (Files.isDirectory(llm)) {
            try (var files = Files.list(llm)) {
                for (Path f : files.filter(x -> x.toString().endsWith(".json")).toList()) {
                    final var m = java.util.regex.Pattern.compile("\"apiKeyEnv\"\\s*:\\s*\"([^\"]+)\"")
                            .matcher(Files.readString(f));
                    if (m.find()) {
                        names.add(m.group(1));
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        env.keySet().removeIf(k -> names.contains(k) || k.toUpperCase(java.util.Locale.ROOT).contains("API_KEY"));
    }

    /** {@code path} relative to {@code base} with '/', or a usage error naming {@code what} if it is outside. */
    static String inside(Path base, String path, String what) {
        final Path b = base.toAbsolutePath().normalize();
        final Path p = Path.of(path).toAbsolutePath().normalize();
        if (!p.startsWith(b)) {
            throw new UsageError(what + " must be inside " + CliPaths.generic(b.toString()) + " for a replay through the gateway: " + path);
        }
        final String rel = CliPaths.generic(b.relativize(p).toString());
        return rel.isEmpty() ? "." : rel;
    }
}
