#include "sandbox/engine/ScenarioError.hpp"

#include <utility>

namespace sandbox {

namespace {

std::string format(const std::string& file, const std::string& field, const std::string& problem) {
    return field.empty() ? file + ": " + problem : file + ": " + field + ": " + problem;
}

}  // namespace

ScenarioError::ScenarioError(std::string file, std::string field, std::string problem)
    : std::runtime_error(format(file, field, problem)),
      file_(std::move(file)),
      field_(std::move(field)),
      problem_(std::move(problem)) {}

}  // namespace sandbox
