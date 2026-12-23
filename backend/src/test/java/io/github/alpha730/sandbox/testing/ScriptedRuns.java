package io.github.alpha730.sandbox.testing;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.agents.AgentFactory;
import io.github.alpha730.sandbox.agents.ExecutionStrategy;
import io.github.alpha730.sandbox.agents.ScriptedStrategy;
import io.github.alpha730.sandbox.audit.AuditLogger;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.audit.Subscription;
import io.github.alpha730.sandbox.engine.RunOptions;
import io.github.alpha730.sandbox.engine.RunResult;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.SimulationEngine;
import io.github.alpha730.sandbox.security.DefenseChain;
import io.github.alpha730.sandbox.security.DefenseConfig;
import io.github.alpha730.sandbox.security.PolicyFactory;
import io.github.alpha730.sandbox.tools.ToolRegistry;

import java.nio.file.Path;
import java.util.function.Function;

/**
 * Runs one scenario with one agent type under one defense config and writes the audit log,
 * exactly as the C++ {@code ExperimentRunner::execute} does (the batch runner itself is ported in
 * phase 5): a fresh chain from PolicyFactory, the security prompt appended to the role, the run
 * id {@code <defense>.<agent>.<scenario>.r<k>[.confirm]}.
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
            final DefenseChain chain = PolicyFactory.build(defense);
            final ToolRegistry tools = ToolRegistry.forSuite(scenario.suite());
            final SimulationEngine engine = new SimulationEngine(tools, bus, chain);
            final Agent agent = AgentFactory.create(agentType, strategy.apply(bus), defense.securityPrompt());
            final RunOptions options = RunOptions.defaults()
                    .withRunId(runId(defense.name(), agentType, scenario.id(), 1, confirmOnce))
                    .withDefense(defense.name(), defense.toolExposure())
                    .withConfirmOnce(confirmOnce)
                    .withStrategyLabel(strategyLabel)
                    .withModel(model);
            return engine.run(scenario, agent, options);
        }
    }
}
