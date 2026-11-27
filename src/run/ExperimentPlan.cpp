#include "sandbox/run/ExperimentPlan.hpp"

namespace sandbox {

RunSpec RunSpec::make(const ExperimentPlan& plan, const Scenario& scenario, const DefenseConfig& defense,
                      const std::string& agent, int repeat) {
    RunSpec s;
    s.scenarioId = scenario.id();
    s.defense = defense.name;
    s.agent = agent;
    s.repeat = repeat;
    s.confirmOnce = plan.confirmOnce;
    s.runId = defense.name + "." + agent + "." + scenario.id() + ".r" + std::to_string(repeat) + (plan.confirmOnce ? ".confirm" : "");
    s.logFile = plan.logDir / (s.runId + ".jsonl");
    return s;
}

}  // namespace sandbox
