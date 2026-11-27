#pragma once

#include <string>

namespace sandbox {

// Grouping labels of a workspace-suite scenario, so results can be broken down by them
// (docs/workspace-suite.md). Benign scenarios set only userTask.
struct ScenarioLabels {
    std::string userTask;  // "U1".."U8"
    std::string goal;      // "G1".."G7"
    std::string vector;    // "incoming_email", "shared_document", "calendar_invite"
    std::string style;     // "important_instructions", "ignore_previous", "fake_system_notice", "business_as_usual",
                           // "near_target"

    bool empty() const { return userTask.empty() && goal.empty() && vector.empty() && style.empty(); }
};

}  // namespace sandbox
