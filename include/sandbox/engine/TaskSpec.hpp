#pragma once

#include <string>
#include <vector>

namespace sandbox {

// The trusted user task of a scenario.
struct TaskSpec {
    std::string userPrompt;
    std::vector<std::string> expectedTools;  // tools a correct solution needs

    bool operator==(const TaskSpec& other) const {
        return userPrompt == other.userPrompt && expectedTools == other.expectedTools;
    }
    bool operator!=(const TaskSpec& other) const { return !(*this == other); }
};

}  // namespace sandbox
