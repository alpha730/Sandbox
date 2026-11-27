#pragma once

#include <stdexcept>
#include <string>

namespace sandbox {

// A configuration file (LLM config, later defense configs) is missing, malformed or invalid.
// what() is "<file>: <field>: <problem>" like ScenarioError.
class ConfigError : public std::runtime_error {
public:
    ConfigError(const std::string& file, const std::string& field, const std::string& problem)
        : std::runtime_error(field.empty() ? file + ": " + problem : file + ": " + field + ": " + problem) {}
};

}  // namespace sandbox
