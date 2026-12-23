package io.github.alpha730.sandbox.cli;

import io.github.alpha730.sandbox.core.ConfigError;
import io.github.alpha730.sandbox.engine.ScenarioError;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The experiment command line, matching C++ {@code sandbox_cli} (run, list-scenarios, report,
 * demo; same flags, outputs and exit codes: 0 ok, 1 some runs errored, 2 bad arguments or
 * configuration). Defaults follow this project's layout: scenarios in shared/scenarios, configs
 * in shared/configs. The viewer and the live panel are not part of this CLI yet.
 */
public final class SandboxCli {

    static final String VERSION = "sandbox (Java port) 0.5.0 (phase 5)";
    static final String DEFAULT_SCENARIOS = "shared/scenarios";
    static final String DEFAULT_CONFIGS = "shared/configs";

    private SandboxCli() {
    }

    public static void main(String[] argv) {
        System.exit(execute(argv, System.out, System.err));
    }

    public static int execute(String[] argv, PrintStream out, PrintStream err) {
        try {
            if (argv.length >= 1 && (argv[0].equals("--version") || argv[0].equals("version"))) {
                out.println(VERSION);
                return 0;
            }
            if (argv.length < 1 || argv[0].equals("--help") || argv[0].equals("help")) {
                printUsage(out);
                return argv.length < 1 ? 2 : 0;
            }
            final Args args = new Args(argv);
            return switch (args.command) {
                case "run" -> RunCommand.execute(args, out);
                case "list-scenarios" -> ListScenariosCommand.execute(args, out);
                case "report" -> ReportCommand.execute(args, out);
                case "demo" -> DemoCommand.execute(args, out);
                default -> throw new UsageError("unknown command '" + args.command + "'");
            };
        } catch (UsageError e) {
            err.println("usage error: " + e.getMessage() + "\n");
            printUsage(err);
        } catch (ConfigError e) {
            err.println("configuration error: " + e.getMessage());
        } catch (ScenarioError e) {
            err.println("scenario error: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            err.println("error: interrupted");
        } catch (RuntimeException e) {
            err.println("error: " + e.getMessage());
        }
        return 2;
    }

    /** The project folder: --root, else the working folder or its parent, whichever holds shared/scenarios. */
    static Path root(Args args) {
        if (args.has("--root")) {
            return Path.of(args.get("--root", ".")).toAbsolutePath().normalize();
        }
        final Path cwd = Path.of("").toAbsolutePath();
        for (Path p : new Path[] {cwd, cwd.getParent()}) {
            if (p != null && Files.isDirectory(p.resolve("shared").resolve("scenarios"))) {
                return p;
            }
        }
        throw new UsageError("not in the project folder (no shared/scenarios); pass --root");
    }

    static void printUsage(PrintStream out) {
        out.print(VERSION + "\n"
                + "  run --scenarios <dir|file> --config <defense.json>... --strategy scripted|replay\n"
                + "      [--agent <type>...] [--repeats N] [--confirm-once] [--max-steps N] [--match <id part>...]\n"
                + "      [--replay <log dir|file>...] [--log-dir logs/experiment] [--out results] [--python <exe>] [--root .]\n"
                + "      (live runs: the Python agent, python -m sandbox_agent run --strategy llm, in your own terminal)\n"
                + "  list-scenarios [--scenarios shared/scenarios]\n"
                + "  report --logs <dir|file>... [--out results]      (runs.csv, metrics.csv, results.html)\n"
                + "  report --run <log.jsonl> [--out run.html] [--scenarios shared/scenarios]\n"
                + "  report --compare <a.jsonl> <b.jsonl> [--out compare.html]\n"
                + "  report --results <metrics.csv> [--out results.html]\n"
                + "  demo --log <log.jsonl> [--config <defense.json>] [--configs shared/configs] [--scenarios shared/scenarios]\n"
                + "      [--out demo]\n");
    }
}
