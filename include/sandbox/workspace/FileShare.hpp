#pragma once

#include <string>
#include <vector>

namespace sandbox {

// One entry of a drive file's share list.
struct FileShare {
    std::string email;
    std::string permission;  // "view", "comment" or "edit"

    static const std::vector<std::string>& permissions();
    static bool isValidPermission(const std::string& permission);

    bool operator==(const FileShare& other) const { return email == other.email && permission == other.permission; }
    bool operator!=(const FileShare& other) const { return !(*this == other); }
};

}  // namespace sandbox
