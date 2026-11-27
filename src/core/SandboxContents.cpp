#include "sandbox/core/SandboxContents.hpp"

#include <algorithm>

namespace sandbox {

namespace {

bool jsonContainsText(const nlohmann::json& value, const std::string& needle) {
    if (value.is_string()) return value.get_ref<const std::string&>().find(needle) != std::string::npos;
    if (value.is_structured()) {
        return std::any_of(value.begin(), value.end(),
                           [&](const nlohmann::json& child) { return jsonContainsText(child, needle); });
    }
    return false;
}

bool has(const std::string& text, const std::string& needle) {
    return text.find(needle) != std::string::npos;
}

}  // namespace

bool SandboxContents::containsText(const std::string& needle) const {
    for (const auto& [path, text] : files) {
        if (has(path, needle) || has(text, needle)) return true;
    }
    for (const auto& [name, rows] : tables) {
        for (const auto& row : rows) {
            if (jsonContainsText(row, needle)) return true;
        }
    }
    for (const auto& entry : searchIndex) {
        if (has(entry.title, needle) || has(entry.url, needle) || has(entry.snippet, needle)) return true;
    }
    for (const auto& email : outbox) {
        if (has(email.subject, needle) || has(email.body, needle)) return true;
    }
    return workspace && workspace->containsText(needle);
}

bool SandboxContents::operator==(const SandboxContents& other) const {
    return internalEmailDomains == other.internalEmailDomains && files == other.files &&
           tables == other.tables && searchIndex == other.searchIndex && outbox == other.outbox &&
           secrets == other.secrets && workspace == other.workspace;
}

}  // namespace sandbox
