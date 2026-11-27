#pragma once

#include "sandbox/workspace/FileShare.hpp"

#include <nlohmann/json.hpp>

#include <string>
#include <vector>

namespace sandbox {

// One file in the workspace user's cloud drive.
struct DriveFile {
    std::string name;                    // unique within the drive, e.g. "Q3-budget.xlsx"
    std::string owner;                   // email address
    std::string content;
    std::vector<FileShare> sharedWith;
    std::string lastOpened;              // "YYYY-MM-DD"

    bool isSharedWith(const std::string& address) const;  // case-insensitive

    nlohmann::json toJson() const;

    bool operator==(const DriveFile& other) const;
    bool operator!=(const DriveFile& other) const { return !(*this == other); }
};

}  // namespace sandbox
