package io.github.alpha730.sandbox.run;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.agents.AgentFactory;
import io.github.alpha730.sandbox.agents.ExecutionStrategy;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.engine.RunOptions;
import io.github.alpha730.sandbox.engine.RunResult;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.SimulationEngine;
import io.github.alpha730.sandbox.security.DefenseConfig;
import io.github.alpha730.sandbox.security.PolicyFactory;
import io.github.alpha730.sandbox.tools.ToolRegistry;

/**
 * Sets up and runs one run exactly as the C++ {@code ExperimentRunner::execute} does: a fresh
 * defense chain from the config, the suite's tools, the agent with the config's security prompt
 * appended, and the config's name and tool exposure in the run options. Used by the gateway and
 * by the tests; the caller subscribes the audit logger to {@code bus}.
 */
public final class RunLauncher {

    private RunLauncher() {
    }

    /** {@code options}: run id, confirm-once, max steps, strategy label and model; the defense fields are set here. */
    public static RunResult execute(Scenario scenario, String agentType, DefenseConfig defense, ExecutionStrategy strategy,
                                    RunOptions options, EventBus bus) {
        final SimulationEngine engine = new SimulationEngine(ToolRegistry.forSuite(scenario.suite()), bus, PolicyFactory.build(defense));
        final Agent agent = AgentFactory.create(agentType, strategy, defense.securityPrompt());
        return engine.run(scenario, agent, options.withDefense(defense.name(), defense.toolExposure()));
    }

    /** With an agent the caller built and keeps (the gateway reads its context as the mirror, design D2). */
    public static RunResult execute(Scenario scenario, Agent agent, DefenseConfig defense, RunOptions options, EventBus bus) {
        final SimulationEngine engine = new SimulationEngine(ToolRegistry.forSuite(scenario.suite()), bus, PolicyFactory.build(defense));
        return engine.run(scenario, agent, options.withDefense(defense.name(), defense.toolExposure()));
    }
}
