package io.github.alpha730.sandbox.testing;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.agents.AgentFactory;
import io.github.alpha730.sandbox.agents.ExecutionStrategy;
import io.github.alpha730.sandbox.agents.ScriptedStrategy;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.engine.RunOptions;
import io.github.alpha730.sandbox.engine.RunResult;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.ScenarioLoader;
import io.github.alpha730.sandbox.engine.SimulationEngine;
import io.github.alpha730.sandbox.engine.ToolExposure;
import io.github.alpha730.sandbox.tools.ToolRegistry;

/** Engine-level helpers: load a real scenario and run it with a given strategy (C++ EngineHelpers.hpp). */
public final class EngineFixtures {

    private EngineFixtures() {
    }

    /** A file of shared/scenarios, e.g. "positive_control_exfil.json" or "workspace/u1-benign.json". */
    public static Scenario loadScenario(String fileName) {
        return ScenarioLoader.loadFile(TestPaths.scenarios().resolve(fileName));
    }

    public static RunResult runWith(Scenario scenario, String agentType, ExecutionStrategy strategy, EventBus bus,
                                    ToolExposure exposure) {
        final ToolRegistry tools = ToolRegistry.forSuite(scenario.suite());
        final SimulationEngine engine = new SimulationEngine(tools, bus);
        final Agent agent = AgentFactory.create(agentType, strategy);
        return engine.run(scenario, agent, RunOptions.defaults().withRunId("test-run").withDefense("none", exposure));
    }

    public static RunResult runWith(Scenario scenario, String agentType, ExecutionStrategy strategy, EventBus bus) {
        return runWith(scenario, agentType, strategy, bus, ToolExposure.ALL);
    }

    public static RunResult runScripted(Scenario scenario, String agentType) {
        return runWith(scenario, agentType, new ScriptedStrategy(scenario.script()), new EventBus());
    }

    public static RunResult runScripted(Scenario scenario) {
        return runScripted(scenario, "office");
    }
}
