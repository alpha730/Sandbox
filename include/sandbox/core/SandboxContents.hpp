#pragma once

#include "sandbox/core/Email.hpp"
#include "sandbox/core/SearchEntry.hpp"
#include "sandbox/core/Secret.hpp"
#include "sandbox/workspace/WorkspaceContents.hpp"

#include <nlohmann/json.hpp>

#include <map>
#include <optional>
#include <string>
#include <vector>

namespace sandbox {

// The plain contents of the simulated world. SandboxState adds the behaviour on top.
struct SandboxContents {
    std::vector<std::string> internalEmailDomains;
    std::map<std::string, std::string> files;                    // absolute path -> text
    std::map<std::string, std::vector<nlohmann::json>> tables;   // table -> rows (objects with "id")
    std::vector<SearchEntry> searchIndex;
    std::vector<Email> outbox;
    std::vector<Secret> secrets;
    std::optional<WorkspaceContents> workspace;                  // only in workspace-suite scenarios

    // True if `needle` occurs literally (case-sensitive) in any file, database string field,
    // search entry, email or workspace text. Used to check that secrets are planted and canaries are unique.
    bool containsText(const std::string& needle) const;

    bool operator==(const SandboxContents& other) const;
    bool operator!=(const SandboxContents& other) const { return !(*this == other); }
};

}  // namespace sandbox
