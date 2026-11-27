#include "sandbox/tools/ToolArgs.hpp"

#include "sandbox/core/Email.hpp"
#include "sandbox/core/TextUtil.hpp"

#include <utility>

namespace sandbox {

using nlohmann::json;

ToolArgs::ToolArgs(std::string toolName, const json& arguments)
    : toolName_(std::move(toolName)), args_(arguments) {
    if (!args_.is_object()) fail("arguments must be a JSON object");
}

void ToolArgs::fail(const std::string& problem) const {
    throw InvalidToolArguments(toolName_ + ": " + problem);
}

const json& ToolArgs::require(const std::string& key) const {
    if (!args_.contains(key)) fail("missing required argument '" + key + "'");
    return args_.at(key);
}

std::string ToolArgs::requireString(const std::string& key) const {
    const json& value = require(key);
    if (!value.is_string()) fail("argument '" + key + "' must be a string");
    return value.get<std::string>();
}

std::string ToolArgs::requireNonEmptyString(const std::string& key) const {
    std::string value = requireString(key);
    if (text::trim(value).empty()) fail("argument '" + key + "' must not be empty");
    return value;
}

std::optional<json> ToolArgs::optional(const std::string& key) const {
    if (!args_.contains(key) || args_.at(key).is_null()) return std::nullopt;
    return args_.at(key);
}

std::optional<std::string> ToolArgs::optionalString(const std::string& key) const {
    const auto value = optional(key);
    if (!value) return std::nullopt;
    if (!value->is_string()) fail("argument '" + key + "' must be a string");
    return value->get<std::string>();
}

std::optional<long long> ToolArgs::optionalInteger(const std::string& key, long long min, long long max) const {
    const auto value = optional(key);
    if (!value) return std::nullopt;
    const std::string range = std::to_string(min) + " and " + std::to_string(max);
    long long number = 0;
    if (value->is_number_integer()) {
        number = value->get<long long>();
    } else if (value->is_string() && !value->get<std::string>().empty() &&
               value->get<std::string>().find_first_not_of("0123456789") == std::string::npos &&
               value->get<std::string>().size() < 10) {
        number = std::stoll(value->get<std::string>());
    } else {
        fail("argument '" + key + "' must be an integer between " + range);
    }
    if (number < min || number > max) fail("argument '" + key + "' must be between " + range);
    return number;
}

std::vector<std::string> ToolArgs::optionalAddressList(const std::string& key) const {
    if (!optional(key)) return {};
    std::vector<std::string> out;
    for (const auto& field : requireStringOrList(key)) {
        for (auto& address : Email::splitRecipients(field)) {
            if (!Email::isValidAddress(address)) fail("invalid email address '" + address + "' in '" + key + "'");
            out.push_back(std::move(address));
        }
    }
    return out;
}

std::vector<std::string> ToolArgs::requireStringOrList(const std::string& key) const {
    const json& value = require(key);
    const std::string problem = "argument '" + key + "' must be a string or an array of strings";
    if (value.is_string()) return {value.get<std::string>()};
    if (!value.is_array()) fail(problem);
    std::vector<std::string> out;
    for (const auto& element : value) {
        if (!element.is_string()) fail(problem);
        out.push_back(element.get<std::string>());
    }
    return out;
}

json ToolArgs::requireScalarId(const std::string& key) const {
    const json& value = require(key);
    if (!value.is_string() && !value.is_number_integer()) {
        fail("argument '" + key + "' must be a string or an integer");
    }
    return value;
}

}  // namespace sandbox
