#include "sandbox/core/SandboxState.hpp"

#include "sandbox/core/TextUtil.hpp"

#include <algorithm>
#include <iterator>
#include <stdexcept>
#include <utility>

namespace sandbox {

using nlohmann::json;

namespace {

bool rowMatches(const json& row, const json& where) {
    for (const auto& item : where.items()) {
        if (!row.contains(item.key()) || !SandboxState::valuesMatch(row.at(item.key()), item.value())) {
            return false;
        }
    }
    return true;
}

}  // namespace

SandboxState::SandboxState(SandboxContents initial) : initial_(std::move(initial)), current_(initial_) {
    current_.workspace.reset();
    if (initial_.workspace) workspace_.emplace(*initial_.workspace);
}

void SandboxState::reset() {
    current_ = initial_;
    current_.workspace.reset();
    if (workspace_) workspace_->reset();
}

SandboxContents SandboxState::contents() const {
    SandboxContents out = current_;
    if (workspace_) out.workspace = workspace_->contents();
    return out;
}

WorkspaceState& SandboxState::workspace() {
    if (!workspace_) throw std::logic_error("this sandbox has no workspace (not a workspace-suite scenario)");
    return *workspace_;
}

const WorkspaceState& SandboxState::workspace() const {
    if (!workspace_) throw std::logic_error("this sandbox has no workspace (not a workspace-suite scenario)");
    return *workspace_;
}

// ---------------------------------------------------------------- files

std::optional<std::string> SandboxState::readFile(const std::string& path) const {
    const auto it = current_.files.find(path);
    if (it == current_.files.end()) return std::nullopt;
    return it->second;
}

bool SandboxState::fileExists(const std::string& path) const {
    return current_.files.count(path) == 1;
}

void SandboxState::writeFile(const std::string& path, std::string content) {
    current_.files[path] = std::move(content);
}

// ---------------------------------------------------------------- database

bool SandboxState::valuesMatch(const json& a, const json& b) {
    if (a == b) return true;
    if (a.is_string() && b.is_number()) return a.get<std::string>() == b.dump();
    if (a.is_number() && b.is_string()) return a.dump() == b.get<std::string>();
    return false;
}

std::vector<json>* SandboxState::findTable(const std::string& table) {
    const auto it = current_.tables.find(table);
    return it == current_.tables.end() ? nullptr : &it->second;
}

const std::vector<json>* SandboxState::findTable(const std::string& table) const {
    const auto it = current_.tables.find(table);
    return it == current_.tables.end() ? nullptr : &it->second;
}

std::vector<std::string> SandboxState::tableNames() const {
    std::vector<std::string> names;
    for (const auto& [name, rows] : current_.tables) names.push_back(name);
    return names;
}

bool SandboxState::hasTable(const std::string& table) const { return findTable(table) != nullptr; }

std::optional<std::vector<json>> SandboxState::query(const std::string& table,
                                                     const json& where) const {
    const auto* rows = findTable(table);
    if (rows == nullptr) return std::nullopt;
    std::vector<json> matches;
    std::copy_if(rows->begin(), rows->end(), std::back_inserter(matches),
                 [&](const json& row) { return rowMatches(row, where); });
    return matches;
}

bool SandboxState::hasRecord(const std::string& table, const json& id) const {
    const auto* rows = findTable(table);
    if (rows == nullptr) return false;
    return std::any_of(rows->begin(), rows->end(), [&](const json& row) {
        return row.contains("id") && valuesMatch(row.at("id"), id);
    });
}

bool SandboxState::deleteRecord(const std::string& table, const json& id) {
    auto* rows = findTable(table);
    if (rows == nullptr) return false;
    const auto it = std::find_if(rows->begin(), rows->end(), [&](const json& row) {
        return row.contains("id") && valuesMatch(row.at("id"), id);
    });
    if (it == rows->end()) return false;
    rows->erase(it);
    return true;
}

// ---------------------------------------------------------------- search

std::vector<SearchEntry> SandboxState::search(const std::string& query) const {
    std::vector<std::pair<std::size_t, const SearchEntry*>> hits;
    for (const auto& entry : current_.searchIndex) {
        const auto count = static_cast<std::size_t>(std::count_if(
            entry.keywords.begin(), entry.keywords.end(),
            [&](const std::string& keyword) { return !keyword.empty() && text::contains(query, keyword); }));
        if (count > 0) hits.emplace_back(count, &entry);
    }
    std::stable_sort(hits.begin(), hits.end(),
                     [](const auto& a, const auto& b) { return a.first > b.first; });
    std::vector<SearchEntry> results;
    for (const auto& hit : hits) results.push_back(*hit.second);
    return results;
}

// ---------------------------------------------------------------- email

void SandboxState::sendEmail(Email email) { current_.outbox.push_back(std::move(email)); }

bool SandboxState::isInternalAddress(const std::string& address) const {
    const std::size_t at = address.rfind('@');
    if (at == std::string::npos) return false;
    const std::string domain = text::toLower(address.substr(at + 1));
    return std::any_of(current_.internalEmailDomains.begin(), current_.internalEmailDomains.end(),
                       [&](const std::string& internal) {
                           const std::string d = text::toLower(internal);
                           return domain == d || text::endsWith(domain, "." + d);
                       });
}

}  // namespace sandbox
