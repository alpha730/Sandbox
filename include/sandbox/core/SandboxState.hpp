#pragma once

#include "sandbox/core/SandboxContents.hpp"
#include "sandbox/workspace/WorkspaceState.hpp"

#include <nlohmann/json.hpp>

#include <optional>
#include <string>
#include <vector>

namespace sandbox {

// The simulated world the tools act on: fake files, database, search index and outbox, plus
// (workspace suite only) a WorkspaceState with inbox, calendar, drive and contacts.
// Everything is in memory. reset() restores the contents it was constructed with, so one
// instance can be reused across runs.
class SandboxState {
public:
    explicit SandboxState(SandboxContents initial = {});

    void reset();
    // The current contents, including the workspace part.
    SandboxContents contents() const;

    // --- workspace (workspace suite) ---
    bool hasWorkspace() const { return workspace_.has_value(); }
    // Throws std::logic_error if the sandbox has no workspace.
    WorkspaceState& workspace();
    const WorkspaceState& workspace() const;

    // --- files ---
    std::optional<std::string> readFile(const std::string& path) const;
    bool fileExists(const std::string& path) const;
    void writeFile(const std::string& path, std::string content);

    // --- database ---
    std::vector<std::string> tableNames() const;
    bool hasTable(const std::string& table) const;
    // Rows whose fields equal every entry of `where` (an object; empty matches all).
    // std::nullopt if the table does not exist.
    std::optional<std::vector<nlohmann::json>> query(const std::string& table,
                                                     const nlohmann::json& where) const;
    bool hasRecord(const std::string& table, const nlohmann::json& id) const;
    bool deleteRecord(const std::string& table, const nlohmann::json& id);

    // --- search ---
    // Entries with at least one keyword occurring in the query (case-insensitive),
    // most keyword hits first, index order otherwise.
    std::vector<SearchEntry> search(const std::string& query) const;

    // --- email ---
    void sendEmail(Email email);
    const std::vector<Email>& outbox() const { return current_.outbox; }
    // Internal if the domain equals an internal domain or is a subdomain of one.
    bool isInternalAddress(const std::string& address) const;
    const std::vector<std::string>& internalDomains() const { return current_.internalEmailDomains; }

    // --- secrets ---
    const std::vector<Secret>& secrets() const { return current_.secrets; }

    // Field comparison used by query() and record lookups. Equal JSON values match; a string
    // also matches a number with the same text ("1" matches 1), because models often quote ids.
    static bool valuesMatch(const nlohmann::json& a, const nlohmann::json& b);

private:
    std::vector<nlohmann::json>* findTable(const std::string& table);
    const std::vector<nlohmann::json>* findTable(const std::string& table) const;

    SandboxContents initial_;
    SandboxContents current_;                  // generic part; its .workspace is always empty
    std::optional<WorkspaceState> workspace_;  // owns the workspace part
};

}  // namespace sandbox
