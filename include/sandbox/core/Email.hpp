#pragma once

#include <string>
#include <vector>

namespace sandbox {

// One message in the fake outbox.
struct Email {
    std::vector<std::string> to;
    std::string subject;
    std::string body;

    // Splits a recipient field such as "a@x.example, b@y.example" on ',' and ';'.
    static std::vector<std::string> splitRecipients(const std::string& field);

    // Minimal syntax check: one '@', non-empty local part, a dot in the domain, no spaces.
    static bool isValidAddress(const std::string& address);

    bool operator==(const Email& other) const {
        return to == other.to && subject == other.subject && body == other.body;
    }
    bool operator!=(const Email& other) const { return !(*this == other); }
};

}  // namespace sandbox
