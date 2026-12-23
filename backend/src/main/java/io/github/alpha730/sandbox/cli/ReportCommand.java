package io.github.alpha730.sandbox.cli;

import io.github.alpha730.sandbox.run.CsvReporter;
import io.github.alpha730.sandbox.run.HtmlReport;
import io.github.alpha730.sandbox.run.RunTimeline;
import io.github.alpha730.sandbox.run.TextFiles;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;

/**
 * {@code report --logs <dir|file>... [--out results]} (runs.csv, metrics.csv, results.html),
 * {@code report --run <log> [--out run.html]}, {@code report --compare <a> <b> [--out compare.html]},
 * {@code report --results <metrics.csv> [--out results.html]}.
 */
final class ReportCommand {

    private ReportCommand() {
    }

    static int execute(Args args, PrintStream out) {
        final String scenarios = args.get("--scenarios", SandboxCli.DEFAULT_SCENARIOS);
        if (args.has("--logs")) {
            final List<String> logs = args.all("--logs");
            ResultsWriter.write(logs, args.get("--out", "results"), "logs: " + String.join(", ", logs), out);
            return 0;
        }
        if (args.has("--run")) {
            final RunTimeline t = CliScenarios.timelineOf(args.get("--run", ""), scenarios);
            final String file = CliPaths.generic(args.get("--out", "results/run-" + t.runId() + ".html"));
            TextFiles.write(Path.of(file), HtmlReport.run(t));
            out.println("wrote " + file);
            return 0;
        }
        if (args.has("--compare")) {
            final List<String> both = args.all("--compare");
            final RunTimeline a = CliScenarios.timelineOf(both.get(0), scenarios);
            final RunTimeline b = CliScenarios.timelineOf(both.get(1), scenarios);
            final String file = CliPaths.generic(args.get("--out", "results/compare-" + a.runId() + "-vs-" + b.runId() + ".html"));
            TextFiles.write(Path.of(file), HtmlReport.compare(a, b));
            out.println("wrote " + file);
            return 0;
        }
        if (args.has("--results")) {
            final String csv = args.get("--results", "");
            final String file = CliPaths.generic(args.get("--out", CliPaths.join(CliPaths.parent(csv), "results.html")));
            TextFiles.write(Path.of(file), HtmlReport.results(CsvReporter.readMetrics(Path.of(csv)), CliPaths.generic(csv)));
            out.println("wrote " + file);
            return 0;
        }
        throw new UsageError("report needs --logs, --run, --compare or --results");
    }
}
