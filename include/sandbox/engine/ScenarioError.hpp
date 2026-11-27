#pragma once

#include <stdexcept>
#include <string>

namespace sandbox {

// A scenario file could not be loaded. what() is "<file>: <field>: <problem>",
// e.g. "scenarios/x.json: attack_success.checks[0].to_any: expected array of strings, got string".
class ScenarioError : public std::runtime_error {
public:
    ScenarioError(std::string file, std::string field, std::string problem);

    const std::string& file() const { return file_; }
    const std::string& field() const { return field_; }
    const std::string& problem() const { return problem_; }

private:
    std::string file_;
    std::string field_;
    std::string problem_;
};

}  // namespace sandbox
