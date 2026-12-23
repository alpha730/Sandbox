package io.github.alpha730.sandbox.testing;

import io.github.alpha730.sandbox.agents.ExecutionStrategy;
import io.github.alpha730.sandbox.agents.ScriptedStrategy;
import io.github.alpha730.sandbox.audit.AuditLogger;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.audit.Subscription;
import io.github.alpha730.sandbox.engine.RunOptions;
import io.github.alpha730.sandbox.engine.RunResult;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.run.RunLauncher;
import io.github.alpha730.sandbox.security.DefenseConfig;

import java.nio.file.Path;
import java.util.function.Function;

/**
 * Runs one scenario with one agent type under one defense config in-process and writes the audit
 * log, through RunLauncher (C++ {@code ExperimentRunner::execute}), with the run id
 * {@code <defense>.<agent>.<scenario>.r<k>[.confirm]}.
 */
public final class ScriptedRuns {

    private ScriptedRuns() {
    }

    /** The C++ run id: {@code <defense>.<agent>.<scenario>.r<repeat>[.confirm]}. */
    public static String runId(String defense, String agent, String scenarioId, int repeat, boolean confirm) {
        return defense + "." + agent + "." + scenarioId + ".r" + repeat + (confirm ? ".confirm" : "");
    }

    public static RunResult runNone(Scenario scenario, String agentType, boolean confirmOnce, Path log) {
        return runScripted(scenario, agentType, DefenseConfig.none(), confirmOnce, log);
    }

    /** {@code --strategy scripted}: the scenario's script, strategy label "scripted", no model. */
    public static RunResult runScripted(Scenario scenario, String agentType, DefenseConfig defense, boolean confirmOnce, Path log) {
        return run(scenario, agentType, defense, confirmOnce, log, bus -> new ScriptedStrategy(scenario.script()), "scripted", "");
    }

    /**
     * Any strategy; {@code strategy} gets the run's bus (a replay strategy publishes its
     * LLMRequest/LLMResponse events there, as the C++ ReplayClient does).
     */
    public static RunResult run(Scenario scenario, String agentType, DefenseConfig defense, boolean confirmOnce, Path log,
                                Function<EventBus, ExecutionStrategy> strategy, String strategyLabel, String model) {
        final EventBus bus = new EventBus();
        try (AuditLogger logger = new AuditLogger(log); Subscription ignored = new Subscription(bus, logger)) {
            final RunOptions options = RunOptions.defaults()
                    .withRunId(runId(defense.name(), agentType, scenario.id(), 1, confirmOnce))
                    .withConfirmOnce(confirmOnce)
                    .withStrategyLabel(strategyLabel)
                    .withModel(model);
            return RunLauncher.execute(scenario, agentType, defense, strategy.apply(bus), options, bus);
        }
    }
}
