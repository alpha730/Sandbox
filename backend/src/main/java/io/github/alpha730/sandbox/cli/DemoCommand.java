package io.github.alpha730.sandbox.cli;

import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.run.HtmlReport;
import io.github.alpha730.sandbox.run.LogReader;
import io.github.alpha730.sandbox.run.RunRecord;
import io.github.alpha730.sandbox.run.RunSpec;
import io.github.alpha730.sandbox.run.RunTimeline;
import io.github.alpha730.sandbox.run.TextFiles;
import io.github.alpha730.sandbox.security.DefenseConfig;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code demo --log <log.jsonl> [--config <defense.json>] [--configs shared/configs]
 * [--scenarios shared/scenarios] [--out demo]}: replays a saved run (no network) and writes its
 * HTML timeline; under another defense, also a side-by-side comparison with the original. The
 * replay runs through the Python agent and the gateway (design D6).
 */
final class DemoCommand {

    private DemoCommand() {
    }

    static int execute(Args args, PrintStream out) throws InterruptedException {
        final String log = args.require("--log");
        final List<RunRecord> records = LogReader.readFile(Path.of(log));
        if (records.isEmpty()) {
            throw new UsageError(CliPaths.generic(log) + " has no finished run");
        }
        final RunRecord original = records.get(records.size() - 1);
        final String scenariosDir = args.get("--scenarios", SandboxCli.DEFAULT_SCENARIOS);
        Scenario scenario = null;
        int sameIdPart = 0;
        for (Scenario s : CliScenarios.load(scenariosDir)) {
            if (s.id().equals(original.scenario)) {
                scenario = s;
            }
            sameIdPart += s.id().contains(original.scenario) ? 1 : 0;
        }
        if (sameIdPart > 1) {  // the agent's batch selects scenarios by id part (--match)
            throw new UsageError("scenario id '" + original.scenario + "' is part of other ids under " + scenariosDir);
        }
        if (scenario == null) {
            throw new UsageError("scenario '" + original.scenario + "' not found under " + scenariosDir);
        }
        final String configFile = args.get("--config",
                CliPaths.join(args.get("--configs", SandboxCli.DEFAULT_CONFIGS), original.defense + ".json"));
        final DefenseConfig defense = DefenseConfig.loadFile(Path.of(configFile));
        final String agent = original.agent.isEmpty() ? scenario.agentTypes().get(0) : original.agent;
        final String outDir = args.get("--out", "demo");
        final RunSpec spec = RunSpec.make(scenario.id(), defense.name(), agent, 1, original.confirmOnce, Path.of(outDir).resolve("logs"));
        try {
            Files.deleteIfExists(spec.logFile());  // a demo always replays afresh
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        final Path root = SandboxCli.root(args);
        final List<String> agentArgs = new ArrayList<>(List.of("--strategy", "replay",
                "--scenarios", AgentBatch.inside(root.resolve("shared"), scenariosDir, "--scenarios"),
                "--match", scenario.id(), "--defense", RunCommand.sharedName(root, defense, args), "--agent", agent,
                "--log-dir", AgentBatch.inside(root, spec.logFile().getParent().toString(), "--out"),
                "--replay-from", recording(root, log, outDir)));
        if (original.confirmOnce) {
            agentArgs.add("--confirm-once");
        }
        AgentBatch.run(root, agentArgs, AgentBatch.python(args, root));
        final boolean ok = LogReader.isFinished(spec.logFile());

        final String specLog = CliPaths.generic(spec.logFile().toString());
        final RunTimeline replayed = CliScenarios.timelineOf(specLog, scenariosDir);
        final String page = CliPaths.join(outDir, spec.runId() + ".html");
        TextFiles.write(Path.of(page), HtmlReport.run(replayed));
        out.println("replayed " + CliPaths.generic(log) + " (recorded under " + original.defense + ") under " + defense.name()
                + " -> " + page);
        if (!defense.name().equals(original.defense)) {
            final String cmp = CliPaths.join(outDir, "compare-" + original.defense + "-vs-" + defense.name() + ".html");
            TextFiles.write(Path.of(cmp), HtmlReport.compare(CliScenarios.timelineOf(log, scenariosDir), replayed));
            out.println("comparison -> " + cmp);
        }
        return ok ? 0 : 1;
    }

    /** The recording as a path inside the project; one outside it is copied to {@code <out>/recording/} first. */
    private static String recording(Path root, String log, String outDir) {
        final Path p = Path.of(log).toAbsolutePath().normalize();
        if (p.startsWith(root.toAbsolutePath().normalize())) {
            return AgentBatch.inside(root, log, "--log");
        }
        final Path copy = Path.of(outDir).resolve("recording").resolve(p.getFileName());
        try {
            Files.createDirectories(copy.toAbsolutePath().getParent());
            Files.copy(p, copy, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return AgentBatch.inside(root, copy.toString(), "--out");
    }
}
