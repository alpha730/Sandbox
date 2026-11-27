#pragma once

#include <nlohmann/json.hpp>

#include <optional>
#include <stdexcept>
#include <string>
#include <vector>

namespace sandbox {

// Thrown by ToolArgs; tools catch it and return ToolResult::error(what()).
class InvalidToolArguments : public std::invalid_argument {
public:
    using std::invalid_argument::invalid_argument;
};

// Reads a tool call's arguments with messages the model can act on, e.g.
// "send_email: argument 'to' must be a string or an array of strings".
class ToolArgs {
public:
    ToolArgs(std::string toolName, const nlohmann::json& arguments);

    std::string requireString(const std::string& key) const;          // may be empty
    std::string requireNonEmptyString(const std::string& key) const;
    std::optional<nlohmann::json> optional(const std::string& key) const;
    std::optional<std::string> optionalString(const std::string& key) const;
    // An integer (or a string of digits, which models sometimes send) within [min, max].
    std::optional<long long> optionalInteger(const std::string& key, long long min, long long max) const;
    // A string ("a@x, b@y") or an array of strings, flattened into a list.
    std::vector<std::string> requireStringOrList(const std::string& key) const;
    // Email addresses from a string ("a@x, b@y") or an array; each must be valid. A missing or
    // null argument gives an empty list.
    std::vector<std::string> optionalAddressList(const std::string& key) const;
    // A string or a number (record ids).
    nlohmann::json requireScalarId(const std::string& key) const;

    [[noreturn]] void fail(const std::string& problem) const;

private:
    const nlohmann::json& require(const std::string& key) const;

    std::string toolName_;
    const nlohmann::json& args_;
};

}  // namespace sandbox
