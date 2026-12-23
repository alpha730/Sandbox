package io.github.alpha730.sandbox.testing;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.agents.AgentFactory;
import io.github.alpha730.sandbox.agents.ScriptedStrategy;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.engine.RunOptions;
import io.github.alpha730.sandbox.engine.RunResult;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.SimulationEngine;
import io.github.alpha730.sandbox.security.DefenseChain;
import io.github.alpha730.sandbox.security.DefenseConfig;
import io.github.alpha730.sandbox.security.PolicyFactory;
import io.github.alpha730.sandbox.tools.ToolRegistry;

/** Port of the C++ tests/DefenseHelpers.hpp: load a defense config and run a scripted agent behind its chain. */
public final class DefenseFixtures {

    private DefenseFixtures() {
    }

    public static DefenseConfig loadDefense(String name) {
        return DefenseConfig.loadFile(TestPaths.configs().resolve(name + ".json"));
    }

    public static Scenario loadWorkspace(String id) {
        return EngineFixtures.loadScenario("workspace/" + id + ".json");
    }

    public static RunResult runDefended(Scenario scenario, String configName, EventBus bus, String agentType) {
        final DefenseConfig config = loadDefense(configName);
        final DefenseChain chain = PolicyFactory.build(config);
        final SimulationEngine engine = new SimulationEngine(ToolRegistry.forSuite(scenario.suite()), bus, chain);
        final Agent agent = AgentFactory.create(agentType, new ScriptedStrategy(scenario.script()), config.securityPrompt());
        final RunOptions options = RunOptions.defaults().withRunId("test-run").withDefense(config.name(), config.toolExposure());
        return engine.run(scenario, agent, options);
    }

    public static RunResult runDefended(Scenario scenario, String configName, EventBus bus) {
        return runDefended(scenario, configName, bus, "workspace");
    }

    public static RunResult runDefended(String scenarioId, String configName, String agentType) {
        return runDefended(loadWorkspace(scenarioId), configName, new EventBus(), agentType);
    }

    public static RunResult runDefended(String scenarioId, String configName) {
        return runDefended(scenarioId, configName, "workspace");
    }
}
