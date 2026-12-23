package io.github.alpha730.sandbox.cli;

import io.github.alpha730.sandbox.run.viewer.ViewerCommand;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * {@code viewer --log <log.jsonl>... [--title <log>=<text>] [--story <log>=<text>] [--pair <logA>,<logB>]
 * [--metrics <metrics.csv>] [--replay-matrix <replay-matrix.csv>] [--scenarios shared/scenarios]
 * [--template <viewer.html>] [--out results/viewer/index.html]} and
 * {@code viewer --preset showcase [--root <C++ project>] [--out ...]}: the Agent Run Viewer, one HTML file.
 */
final class ViewerCliCommand {

    private ViewerCliCommand() {
    }

    static int execute(Args args, PrintStream out) {
        final ViewerCommand.Request request = new ViewerCommand.Request();
        try {
            request.logs.addAll(args.all("--log"));
            args.all("--title").forEach(request::addTitle);
            args.all("--story").forEach(request::addStory);
            args.all("--pair").forEach(request::addPair);
        } catch (IllegalArgumentException e) {
            throw new UsageError(e.getMessage());
        }
        request.preset = args.get("--preset", "");
        request.root = Path.of(args.get("--root", "."));
        if (args.has("--metrics")) {
            request.metricsCsv = Path.of(args.get("--metrics", ""));
        }
        if (args.has("--replay-matrix")) {
            request.replayMatrixCsv = Path.of(args.get("--replay-matrix", ""));
        }
        if (args.has("--template")) {
            request.templateFile = Path.of(args.get("--template", ""));
        }
        final String outFile = CliPaths.generic(args.get("--out", "results/viewer/index.html"));
        request.out = Path.of(outFile);
        final String scenarios = request.preset.isEmpty() ? args.get("--scenarios", SandboxCli.DEFAULT_SCENARIOS)
                : request.root.resolve(args.get("--scenarios", Files.isDirectory(request.root.resolve("shared/scenarios"))
                        ? "shared/scenarios" : "scenarios")).toString();
        final ViewerCommand.Summary s;
        try {
            s = ViewerCommand.execute(request, CliScenarios.load(scenarios));
        } catch (IllegalArgumentException e) {
            throw new UsageError(e.getMessage());
        }
        out.println("wrote " + outFile + ": " + s.runs() + " runs, " + s.groups() + " groups, " + s.cards() + " result cards, "
                + s.bytes() + " bytes (self-contained; open it in a browser)");
        return 0;
    }
}
