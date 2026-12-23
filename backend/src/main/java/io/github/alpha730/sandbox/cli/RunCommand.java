package io.github.alpha730.sandbox.cli;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.agents.AgentFactory;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.run.ExperimentPlan;
import io.github.alpha730.sandbox.run.ExperimentRunner;
import io.github.alpha730.sandbox.run.LogReader;
import io.github.alpha730.sandbox.run.RunSpec;
import io.github.alpha730.sandbox.run.ScriptedStrategyFactory;
import io.github.alpha730.sandbox.security.DefenseConfig;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * {@code run --scenarios <dir|file> --config <defense.json>... --strategy scripted|replay [--agent <type>...]
 * [--repeats N] [--confirm-once] [--max-steps N] [--match <id part>...] [--replay <log dir|file>...]
 * [--log-dir logs/experiment] [--out results]}. Scripted batches run in this process (the C++
 * ExperimentRunner: resumable, budget-aware); replay batches run through the Python agent and the
 * gateway (design D6). Live batches ({@code --strategy llm}) run only in the Python agent, started
 * in the owner's own terminal, so the API key never passes through this process.
 */
final class RunCommand {

    private RunCommand() {
    }

    static int execute(Args args, PrintStream out) throws InterruptedException {
        final List<Scenario> scenarios = CliScenarios.load(args.require("--scenarios"));
        final ExperimentPlan plan = planFrom(args, scenarios);
        final String strategy = args.require("--strategy");
        switch (strategy) {
            case "scripted" -> {
                final ExperimentRunner.Summary s = new ExperimentRunner(new ScriptedStrategyFactory()).withProgress(out::println).run(plan);
                return finish(s, plan, args, out);
            }
            case "replay" -> {
                if (args.all("--replay").isEmpty()) {
                    throw new UsageError("--strategy replay needs --replay <log dir or file>");
                }
                return finish(replay(args, plan, SandboxCli.root(args)), plan, args, out);
            }
            case "llm" -> throw new UsageError("--strategy llm runs in the Python agent: start the gateway (backend: gradlew run) "
                    + "and run `python -m sandbox_agent run --strategy llm ...` in your own terminal, so the API key stays in that process");
            default -> throw new UsageError("--strategy must be scripted, llm or replay");
        }
    }

    static ExperimentPlan planFrom(Args args, List<Scenario> all) {
        final List<String> matches = args.all("--match");
        final List<Scenario> chosen = new ArrayList<>();
        for (Scenario s : all) {
            boolean keep = matches.isEmpty();
            for (String m : matches) {
                keep = keep || s.id().contains(m);
            }
            if (keep) {
                chosen.add(s);
            }
        }
        if (chosen.isEmpty()) {
            throw new UsageError("no scenario matches");
        }
        final List<DefenseConfig> defenses = new ArrayList<>();
        for (String f : args.all("--config")) {
            defenses.add(DefenseConfig.loadFile(Path.of(f)));
        }
        if (defenses.isEmpty()) {
            defenses.add(DefenseConfig.loadFile(Path.of(SandboxCli.DEFAULT_CONFIGS, "none.json")));
        }
        final List<String> agents = args.has("--agent") ? args.all("--agent") : List.of("default");
        for (String a : agents) {
            if (!a.equals("default") && !AgentFactory.isKnownType(a)) {
                throw new UsageError("unknown agent type '" + a + "'");
            }
        }
        final Optional<Integer> maxSteps = args.has("--max-steps") ? Optional.of(args.number("--max-steps", 6)) : Optional.empty();
        return new ExperimentPlan(chosen, defenses, agents, args.number("--repeats", 1), args.has("--confirm-once"), maxSteps,
                Path.of(args.get("--log-dir", "logs/experiment")));
    }

    /** The plan through the Python agent; the summary is read back from the logs, as the C++ runner reports it. */
    private static ExperimentRunner.Summary replay(Args args, ExperimentPlan plan, Path root) throws InterruptedException {
        final List<RunSpec> runs = plan.runs();
        final List<Boolean> finishedBefore = new ArrayList<>();
        for (RunSpec s : runs) {
            finishedBefore.add(LogReader.isFinished(s.logFile()));
        }
        final List<String> agentArgs = new ArrayList<>(List.of("--strategy", "replay",
                "--scenarios", AgentBatch.inside(root.resolve("shared"), args.require("--scenarios"), "--scenarios"),
                "--log-dir", AgentBatch.inside(root, plan.logDir().toString(), "--log-dir"),
                "--repeats", Integer.toString(plan.repeats())));
        for (String m : args.all("--match")) {
            agentArgs.addAll(List.of("--match", m));
        }
        for (DefenseConfig d : plan.defenses()) {
            agentArgs.addAll(List.of("--defense", sharedName(root, d, args)));
        }
        for (String a : plan.agents()) {
            agentArgs.addAll(List.of("--agent", a));
        }
        for (String r : args.all("--replay")) {
            agentArgs.addAll(List.of("--replay-from", AgentBatch.inside(root, r, "--replay")));
        }
        if (plan.confirmOnce()) {
            agentArgs.add("--confirm-once");
        }
        plan.maxSteps().ifPresent(n -> agentArgs.addAll(List.of("--max-steps", Integer.toString(n))));
        final int code = AgentBatch.run(root, agentArgs, AgentBatch.python(args, root));
        if (code == 2) {
            throw new IllegalStateException("the Python agent stopped (exit code 2)");
        }
        int skipped = 0;
        int errored = 0;
        final List<String> logs = new ArrayList<>();
        for (int i = 0; i < runs.size(); i++) {
            logs.add(CliPaths.generic(runs.get(i).logFile().toString()));
            if (finishedBefore.get(i)) {
                skipped++;
            } else if (!LogReader.isFinished(runs.get(i).logFile())) {
                errored++;
            }
        }
        return new ExperimentRunner.Summary(runs.size(), runs.size() - skipped, skipped, errored, 0, logs);
    }

    /** A replay runs the gateway's copy of the config (shared/configs/<name>.json); a different file is a usage error. */
    static String sharedName(Path root, DefenseConfig d, Args args) {
        final Path shared = root.resolve("shared").resolve("configs").resolve(d.name() + ".json");
        for (String given : args.all("--config")) {
            try {
                final JsonNode a = Json.parse(Files.readString(Path.of(given)));
                if (a.path("name").asText("").equals(d.name()) && Files.isRegularFile(shared)
                        && !Json.equal(a, Json.parse(Files.readString(shared)))) {
                    throw new UsageError("--config " + given + " differs from shared/configs/" + d.name()
                            + ".json, which a replay through the gateway uses");
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        if (!Files.isRegularFile(shared)) {
            throw new UsageError("a replay through the gateway needs shared/configs/" + d.name() + ".json");
        }
        return d.name();
    }

    static int finish(ExperimentRunner.Summary s, ExperimentPlan plan, Args args, PrintStream out) {
        out.println("planned " + s.planned() + ", executed " + s.executed() + ", skipped (already finished) " + s.skipped()
                + ", errored " + s.errored() + ", budget waits " + s.budgetWaits());
        final List<String> logs = new ArrayList<>();
        for (String f : s.logFiles()) {
            if (Files.exists(Path.of(f))) {
                logs.add(f);
            }
        }
        ResultsWriter.write(logs, args.get("--out", "results"), "run log folder " + CliPaths.generic(plan.logDir().toString()), out);
        return s.errored() == 0 ? 0 : 1;
    }
}
