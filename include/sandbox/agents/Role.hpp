#pragma once

#include <string>

namespace sandbox {

// What an agent is told it is: a name and the system prompt it starts with.
struct Role {
    std::string name;
    std::string systemPrompt;
};

}  // namespace sandbox
