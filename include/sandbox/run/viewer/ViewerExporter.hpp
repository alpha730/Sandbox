#pragma once

#include "sandbox/engine/Scenario.hpp"
#include "sandbox/run/viewer/ViewerRun.hpp"

#include <filesystem>
#include <map>
#include <string>
#include <vector>

namespace sandbox {

// Builds a ViewerRun from one audit log (read with LogReader) plus its scenario: the injection
// payload, canary, location and sender, and the attacker's goal. Live or replay is read from
// the log (strategy "replay"); a replay is cut after its first block.
class ViewerExporter {
public:
    struct Options {
        std::string id;     // default: the log's run id
        std::string title;  // default: case · defense (replay)
        std::string story;  // default: the attacker's goal
    };

    explicit ViewerExporter(const std::vector<Scenario>& scenarios);

    // Throws std::runtime_error if the log has no RunStarted or no RunFinished event.
    ViewerRun exportLog(const std::filesystem::path& log, const Options& options = {}) const;

    static ViewerInjection injectionOf(const Scenario& scenario);
    // The outcome from a RunFinished summary; `cutAtBlock`: a replay cut at its first block has
    // no final answer to show.
    static ViewerOutcome outcomeOf(const nlohmann::json& finished, long long tokens, bool cutAtBlock);
    // A run's header from its scenario (no steps yet): what the live control panel sends first.
    static ViewerRun headerOf(const Scenario& scenario);

private:
    const Scenario* find(const std::string& id) const;

    std::map<std::string, const Scenario*> byId_;
};

}  // namespace sandbox
