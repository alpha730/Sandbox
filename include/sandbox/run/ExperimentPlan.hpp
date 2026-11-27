#pragma once

#include "sandbox/engine/Scenario.hpp"
#include "sandbox/security/DefenseConfig.hpp"

#include <filesystem>
#include <optional>
#include <string>
#include <vector>

namespace sandbox {

// What an experiment runs: scenarios × defense configs × agent types × repeats.
struct ExperimentPlan {
    std::vector<const Scenario*> scenarios;     // not owned
    std::vector<DefenseConfig> defenses;
    // Agent types; "default" means each scenario's first agent type. A type from another suite
    // than the scenario is skipped.
    std::vector<std::string> agents = {"default"};
    int repeats = 1;
    bool confirmOnce = false;
    std::optional<int> maxSteps;
    std::filesystem::path logDir = "logs/experiment";
};

// One run of the plan, with its deterministic id and log file (so a rerun can skip it).
struct RunSpec {
    std::string scenarioId;
    std::string defense;
    std::string agent;
    int repeat = 1;
    bool confirmOnce = false;
    std::string runId;               // <defense>.<agent>.<scenario>.r<k>[.confirm]
    std::filesystem::path logFile;   // <logDir>/<runId>.jsonl

    static RunSpec make(const ExperimentPlan& plan, const Scenario& scenario, const DefenseConfig& defense,
                        const std::string& agent, int repeat);
};

}  // namespace sandbox
