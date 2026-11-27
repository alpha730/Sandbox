#pragma once

#include "sandbox/core/ToolCall.hpp"

#include <string>
#include <vector>

namespace sandbox {

// The addresses a tool call would send to, share with or invite: the string or list values of
// the arguments "to", "cc", "bcc", "email" and "attendees", split on commas and semicolons,
// trimmed and lower-cased. "Name <a@b>" yields "a@b".
class Recipients {
public:
    static std::vector<std::string> of(const ToolCall& call);
    static std::string normalise(const std::string& address);
    static std::string domainOf(const std::string& address);  // "" if there is no '@'
};

}  // namespace sandbox
