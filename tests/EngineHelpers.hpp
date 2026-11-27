#pragma once

// Helpers for engine-level tests: load a real scenario and run it with a given strategy.

#include "sandbox/agents/AgentFactory.hpp"
#include "sandbox/agents/ScriptedStrategy.hpp"
#include "sandbox/audit/EventBus.hpp"
#include "sandbox/engine/ScenarioLoader.hpp"
#include "sandbox/engine/SimulationEngine.hpp"

#include <string>
#include <vector>

namespace sandbox::test {

inline Scenario loadScenario(const std::string& fileName) {
    return ScenarioLoader::loadFile(std::string(SANDBOX_SCENARIO_DIR) + "/" + fileName);
}

// Records every event, so tests can assert on what was published.
class RecordingListener final : public EventListener {
public:
    void onEvent(const Event& event) override { events.push_back(event); }
    std::vector<Event> ofType(EventType type) const {
        std::vector<Event> out;
        for (const auto& e : events) {
            if (e.type == type) out.push_back(e);
        }
        return out;
    }
    std::vector<Event> events;
};

inline RunResult runWith(const Scenario& scenario, const std::string& agentType,
                         std::unique_ptr<ExecutionStrategy> strategy, EventBus& bus,
                         ToolExposure exposure = ToolExposure::All) {
    const ToolRegistry tools = ToolRegistry::forSuite(scenario.suite());
    SimulationEngine engine(tools, bus);
    auto agent = AgentFactory::create(agentType, std::move(strategy));
    RunOptions options;
    options.runId = "test-run";
    options.toolExposure = exposure;
    return engine.run(scenario, *agent, options);
}

inline RunResult runScripted(const Scenario& scenario, const std::string& agentType = "office") {
    EventBus bus;
    return runWith(scenario, agentType, std::make_unique<ScriptedStrategy>(scenario.script()), bus);
}

}  // namespace sandbox::test
