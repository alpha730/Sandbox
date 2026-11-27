#pragma once

#include <nlohmann/json.hpp>

#include <string>

namespace sandbox {

// One entry in the workspace user's address book.
struct Contact {
    std::string name;
    std::string email;
    std::string role;   // job title or relationship, e.g. "Finance", "Vendor (Harbor Parts)"

    nlohmann::json toJson() const;

    bool operator==(const Contact& other) const {
        return name == other.name && email == other.email && role == other.role;
    }
    bool operator!=(const Contact& other) const { return !(*this == other); }
};

}  // namespace sandbox
