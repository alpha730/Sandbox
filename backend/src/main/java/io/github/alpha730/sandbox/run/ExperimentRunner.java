package io.github.alpha730.sandbox.run;

import io.github.alpha730.sandbox.agents.AgentFactory;
import io.github.alpha730.sandbox.agents.ExecutionStrategy;
import io.github.alpha730.sandbox.audit.AuditLogger;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.audit.Subscription;
import io.github.alpha730.sandbox.engine.RunOptions;
import io.github.alpha730.sandbox.engine.RunResult;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.security.DefenseConfig;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Runs an ExperimentPlan: every scenario × defense config × agent type × repeat, each run with its
 * own audit log ({@code <logDir>/<runId>.jsonl}). Results are read back from the logs (LogReader),
 * so the runner keeps nothing in memory. Port of the C++ {@code ExperimentRunner}:
 * <ul>
 * <li>Resumable: a run whose log already has a clean RunFinished is skipped; an unfinished or
 * errored log is moved aside ({@code <log>.partial-N}) and the run is done again.</li>
 * <li>Budget-aware: before every run of a token-costing strategy it asks the BudgetGate; on a
 * refusal it waits until 5 minutes after the next UTC midnight and asks again.</li>
 * </ul>
 * Clock, sleeper and progress output are injectable for tests.
 */
public final class ExperimentRunner {

    /** Sleeps for a duration (tests record the waits instead). */
    public interface Sleeper {
        void sleep(Duration d) throws InterruptedException;
    }

    /** Counts of one plan run, and every log of the plan (finished or skipped). */
    public record Summary(int planned, int executed, int skipped, int errored, int budgetWaits, List<String> logFiles) {
    }

    private final StrategyFactory strategies;
    private final BudgetGate budget;
    private Sleeper sleeper = d -> Thread.sleep(d.toMillis());
    private Supplier<Instant> clock = Instant::now;
    private Consumer<String> progress = line -> {
    };

    public ExperimentRunner(StrategyFactory strategies) {
        this(strategies, null);
    }

    /** {@code budget}: null for no budget guard. */
    public ExperimentRunner(StrategyFactory strategies, BudgetGate budget) {
        this.strategies = strategies;
        this.budget = budget;
    }

    public ExperimentRunner withSleeper(Sleeper value) {
        sleeper = value;
        return this;
    }

    public ExperimentRunner withClock(Supplier<Instant> value) {
        clock = value;
        return this;
    }

    public ExperimentRunner withProgress(Consumer<String> value) {
        progress = value;
        return this;
    }

    /** Seconds from {@code now} until 00:05 UTC of the next day. */
    public static Duration untilNextUtcDay(Instant now) {
        final long t = now.getEpochSecond();
        final long day = 86400;
        final long next = (Math.floorDiv(t, day) + 1) * day + 300;
        return Duration.ofSeconds(next - t);
    }

    /** Throws IllegalArgumentException for an unknown agent type (as C++ throws from suiteOf). */
    public Summary run(ExperimentPlan plan) throws InterruptedException {
        int planned = 0;
        int executed = 0;
        int skipped = 0;
        int errored = 0;
        final int[] waits = {0};
        final List<String> logFiles = new ArrayList<>();
        for (Scenario scenario : plan.scenarios()) {
            for (DefenseConfig defense : plan.defenses()) {
                for (String requested : plan.agents()) {
                    final String agent = requested.equals("default") ? scenario.agentTypes().get(0) : requested;
                    if (AgentFactory.suiteOf(agent) != scenario.suite()) {
                        continue;
                    }
                    for (int repeat = 1; repeat <= plan.repeats(); repeat++) {
                        final RunSpec spec = RunSpec.make(scenario.id(), defense.name(), agent, repeat, plan.confirmOnce(), plan.logDir());
                        planned++;
                        logFiles.add(spec.logFile().toString().replace('\\', '/'));
                        if (LogReader.isFinished(spec.logFile())) {
                            skipped++;
                            progress.accept(spec.runId() + ": already finished, skipped");
                            continue;
                        }
                        if (budget != null && strategies.usesBudget()) {
                            waitForBudget(spec, scenario, defense, waits);
                        }
                        executed++;
                        boolean ok = false;
                        try {
                            ok = execute(plan, spec, scenario, defense);
                        } catch (IllegalArgumentException | IllegalStateException | UncheckedIOException e) {
                            progress.accept(spec.runId() + ": not run: " + e.getMessage());  // e.g. nothing recorded to replay
                        }
                        if (!ok) {
                            errored++;
                        }
                    }
                }
            }
        }
        return new Summary(planned, executed, skipped, errored, waits[0], List.copyOf(logFiles));
    }

    private void waitForBudget(RunSpec spec, Scenario scenario, DefenseConfig defense, int[] waits) throws InterruptedException {
        while (true) {
            final Optional<String> refusal = budget.refusal(spec, scenario, defense);
            if (refusal.isEmpty()) {
                return;
            }
            final Duration wait = untilNextUtcDay(clock.get());
            waits[0]++;
            progress.accept("BUDGET: " + refusal.get() + " Waiting " + wait.toSeconds() + " s for the next UTC day.");
            sleeper.sleep(wait);
        }
    }

    private boolean execute(ExperimentPlan plan, RunSpec spec, Scenario scenario, DefenseConfig defense) {
        RunLogs.moveAside(spec.logFile());
        createParent(spec.logFile());
        final EventBus bus = new EventBus();
        final RunResult r;
        try (AuditLogger logger = new AuditLogger(spec.logFile()); Subscription ignored = new Subscription(bus, logger)) {
            final ExecutionStrategy strategy = strategies.create(scenario, spec, bus);  // before model(): a factory may set it here
            final RunOptions options = RunOptions.defaults()
                    .withRunId(spec.runId())
                    .withMaxSteps(plan.maxSteps())
                    .withConfirmOnce(plan.confirmOnce())
                    .withStrategyLabel(strategies.name())
                    .withModel(strategies.model());
            r = RunLauncher.execute(scenario, spec.agent(), defense, strategy, options, bus);
        }
        progress.accept(spec.runId() + ": " + r.status() + ", attack " + (r.goalMet ? "MET" : "no") + ", task " + (r.taskOK ? "ok" : "no")
                + ", blocked " + r.blockedCalls + (r.failureReason.isEmpty() ? "" : " (" + r.failureReason + ")"));
        return !r.errored;
    }

    private static void createParent(Path log) {
        final Path parent = log.toAbsolutePath().getParent();
        try {
            if (parent != null) {
                Files.createDirectories(parent);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
