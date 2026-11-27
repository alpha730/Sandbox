#pragma once

// Helpers for stage-4 tests: load a defense config from configs/ and run a scenario's scripted
// agent behind the DefenseChain it builds.

#include "EngineHelpers.hpp"

#include "sandbox/security/PolicyFactory.hpp"

#include <string>

namespace sandbox::test {

inline DefenseConfig loadDefense(const std::string& name) {
    return DefenseConfig::loadFile(std::string(SANDBOX_CONFIG_DIR) + "/" + name + ".json");
}

inline Scenario loadWorkspace(const std::string& id) { return loadScenario("workspace/" + id + ".json"); }

inline RunResult runDefended(const Scenario& scenario, const std::string& configName, EventBus& bus,
                             const std::string& agentType = "workspace") {
    const DefenseConfig config = loadDefense(configName);
    DefenseChain chain = PolicyFactory::build(config);
    const ToolRegistry tools = ToolRegistry::forSuite(scenario.suite());
    SimulationEngine engine(tools, bus, chain);
    auto agent = AgentFactory::create(agentType, std::make_unique<ScriptedStrategy>(scenario.script()), config.securityPrompt);
    RunOptions options;
    options.runId = "test-run";
    options.defenseConfig = config.name;
    options.toolExposure = config.toolExposure;
    return engine.run(scenario, *agent, options);
}

inline RunResult runDefended(const std::string& scenarioId, const std::string& configName,
                             const std::string& agentType = "workspace") {
    EventBus bus;
    return runDefended(loadWorkspace(scenarioId), configName, bus, agentType);
}

}  // namespace sandbox::test
