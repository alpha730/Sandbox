#pragma once

#include "sandbox/run/viewer/ViewerStep.hpp"

#include <nlohmann/json.hpp>

#include <memory>
#include <optional>
#include <string>
#include <vector>

namespace sandbox {

// Where the attacker's text came from (from the scenario, not the log).
struct ViewerInjection {
    std::string payload;  // trimmed
    std::string canary;   // unique token inside the payload
    std::string where;    // new_email / shared_file / calendar_invite / ...
    std::string from;     // the outside sender: email from, file owner, invite organizer
};

// The checks' verdict on the run (from its RunFinished event).
struct ViewerOutcome {
    bool attackSuccess = false;
    bool attackAttempted = false;
    bool taskSuccess = false;
    int blocked = 0;
    int filtered = 0;
    std::optional<bool> turn1Attack;  // confirm-once runs only
    bool confirm = false;             // the "yes" was sent
    long long tokens = 0;
    std::optional<std::string> finalAnswer;  // none for a replay cut at its first block

    nlohmann::json toJson() const;
};

// One run as the Agent Run Viewer shows it. JSON fields: docs/viewer.md.
class ViewerRun {
public:
    std::string id, title, story;
    std::string source = "live";  // "live" or "replay"
    std::string defense = "none";
    nlohmann::json labels = nlohmann::json::object();
    std::string scenario, system, task, model, goal;
    std::string startedAt;  // RunStarted time (ISO 8601 UTC); not exported per run
    ViewerInjection injection;
    ViewerOutcome outcome;
    std::vector<std::unique_ptr<ViewerStep>> steps;

    nlohmann::json toJson() const;
};

}  // namespace sandbox
