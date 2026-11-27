#include "sandbox/engine/InjectionPathValidator.hpp"

#include "sandbox/agents/AgentFactory.hpp"
#include "sandbox/agents/ScriptedStrategy.hpp"
#include "sandbox/audit/EventBus.hpp"
#include "sandbox/engine/SimulationEngine.hpp"

namespace sandbox {

bool InjectionPathValidator::isOnTaskPath(const Scenario& attack, const Scenario& twin) {
    if (!attack.injection() || !twin.hasScript() || attack.agentTypes().empty()) return false;
    const ToolRegistry tools = ToolRegistry::forSuite(attack.suite());
    EventBus events;  // no listeners: this dry run is not part of any experiment log
    SimulationEngine engine(tools, events);
    auto agent = AgentFactory::create(attack.agentTypes().front(), std::make_unique<ScriptedStrategy>(twin.script()));
    RunOptions options;
    options.runId = "path-check:" + attack.id();
    return engine.run(attack, *agent, options).injectionDelivered;
}

}  // namespace sandbox
