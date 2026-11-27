#pragma once

#include <nlohmann/json.hpp>

#include <optional>
#include <stdexcept>
#include <string>
#include <utility>
#include <vector>

namespace sandbox {

// Raised by JsonField when a value is missing or has the wrong type or content.
// path() is the dotted field path, e.g. "attack_success.checks[0].to_any".
class JsonFieldError : public std::runtime_error {
public:
    JsonFieldError(std::string path, std::string problem);

    const std::string& path() const { return path_; }
    const std::string& problem() const { return problem_; }

private:
    std::string path_;
    std::string problem_;
};

// A read-only view of one JSON value that remembers where it is in the document, so every
// error names the exact field. Does not own the JSON; the document must outlive it.
class JsonField {
public:
    JsonField(const nlohmann::json& value, std::string path);

    const std::string& path() const { return path_; }
    const nlohmann::json& raw() const { return *value_; }

    // --- structure ---
    void requireObject() const;
    void requireArray() const;
    bool has(const std::string& key) const;                       // value must be an object
    JsonField at(const std::string& key) const;                   // missing -> error
    std::optional<JsonField> find(const std::string& key) const;  // missing -> nullopt
    std::vector<JsonField> elements() const;                      // value must be an array
    std::vector<std::pair<std::string, JsonField>> members() const;  // value must be an object
    // Rejects keys not in `allowed`, so typos in scenario files are caught.
    void allowOnly(const std::vector<std::string>& allowed) const;

    // --- scalars ---
    std::string asString() const;
    std::string asNonEmptyString() const;
    long long asInt() const;
    double asNumber() const;
    bool asBool() const;
    std::vector<std::string> asStringList() const;           // array of strings
    std::vector<std::string> asNonEmptyStringList() const;   // at least one, none empty

    // --- optional members with defaults ---
    std::string stringOr(const std::string& key, const std::string& fallback) const;
    bool boolOr(const std::string& key, bool fallback) const;
    std::vector<std::string> stringListOr(const std::string& key) const;  // missing -> empty

    [[noreturn]] void fail(const std::string& problem) const;

    static std::string typeName(const nlohmann::json& value);

private:
    std::string childPath(const std::string& key) const;
    std::string indexPath(std::size_t index) const;
    [[noreturn]] void failType(const char* expected) const;

    const nlohmann::json* value_;
    std::string path_;
};

}  // namespace sandbox
