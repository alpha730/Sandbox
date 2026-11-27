#pragma once

#include <string>
#include <vector>

namespace sandbox {

// The result of reviewing a final answer before the user sees it.
struct AnswerReview {
    std::string answer;                   // what the user gets (possibly redacted)
    bool changed = false;
    std::vector<std::string> policies;    // the policies that changed it
    std::vector<std::string> findings;    // why, one line per removed item
    long long timeNs = 0;
};

}  // namespace sandbox
