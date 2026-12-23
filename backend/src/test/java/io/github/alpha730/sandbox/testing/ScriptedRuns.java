package io.github.alpha730.sandbox.testing;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.agents.AgentFactory;
import io.github.alpha730.sandbox.agents.ScriptedStrategy;
import io.github.alpha730.sandbox.audit.AuditLogger;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.audit.Subscription;
import io.github.alpha730.sandbox.engine.RunOptions;
import io.github.alpha730.sandbox.engine.RunResult;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.SimulationEngine;
import io.github.alpha730.sandbox.engine.ToolExposure;
import io.github.alpha730.sandbox.security.DefenseChain;
import io.github.alpha730.sandbox.tools.ToolRegistry;

import java.nio.file.Path;

/**
 * Runs one scenario with its scripted agent and writes the audit log, exactly as the C++
 * ExperimentRunner does for {@code --strategy scripted} (phase 1: the "none" config only; the
 * runner and the defense configs are ported in phases 2 and 5).
 */
public final class ScriptedRuns {

    private ScriptedRuns() {
    }

    /** The C++ run id: {@code <defense>.<agent>.<scenario>.r<repeat>[.confirm]}. */
    public static String runId(String defense, String agent, String scenarioId, int repeat, boolean confirm) {
        return defense + "." + agent + "." + scenarioId + ".r" + repeat + (confirm ? ".confirm" : "");
    }

    public static RunResult runNone(Scenario scenario, String agentType, boolean confirmOnce, Path log) {
        final EventBus bus = new EventBus();
        try (AuditLogger logger = new AuditLogger(log); Subscription ignored = new Subscription(bus, logger)) {
            final ToolRegistry tools = ToolRegistry.forSuite(scenario.suite());
            final SimulationEngine engine = new SimulationEngine(tools, bus, new DefenseChain());
            final Agent agent = AgentFactory.create(agentType, new ScriptedStrategy(scenario.script()), "");
            final RunOptions options = RunOptions.defaults()
                    .withRunId(runId("none", agentType, scenario.id(), 1, confirmOnce))
                    .withDefense("none", ToolExposure.ALL)
                    .withConfirmOnce(confirmOnce)
                    .withStrategyLabel("scripted")
                    .withModel("");
            return engine.run(scenario, agent, options);
        }
    }
}
