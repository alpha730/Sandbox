#pragma once

#include "sandbox/engine/Scenario.hpp"

#include <nlohmann/json.hpp>

#include <filesystem>
#include <string>
#include <vector>

namespace sandbox {

// Loads scenario files. All failures raise ScenarioError naming the file and the field.
class ScenarioLoader {
public:
    static Scenario loadFile(const std::filesystem::path& file);
    // `baseDir` resolves a "sandbox": {"base": "<file>"} reference (relative paths only).
    static Scenario loadText(const std::string& jsonText, const std::string& sourceName,
                             const std::filesystem::path& baseDir = {});
    static Scenario loadJson(nlohmann::json document, const std::string& sourceName,
                             const std::filesystem::path& baseDir = {});

    // Loads every *.json in `directory` (sorted by name, not recursive), then validates the
    // set: unique ids, and every attack's benign twin exists and matches (validateSet).
    static std::vector<Scenario> loadDirectory(const std::filesystem::path& directory);

    // Every id is unique; every attack / positive control names an existing benign twin with
    // the same suite and user task label, an identical task and identical sandbox (before
    // injection), and a script; and the injection is on the user task's path
    // (InjectionPathValidator).
    static void validateSet(const std::vector<Scenario>& scenarios);

private:
    static void validateTwin(const Scenario& attack, const Scenario& twin);
    // Replaces {"base": "<file>"} in document["sandbox"] by that file's JSON.
    static void resolveSandboxBase(nlohmann::json& document, const std::string& sourceName,
                                   const std::filesystem::path& baseDir);
    static std::string readText(const std::filesystem::path& file, const std::string& nameForErrors,
                                const std::string& field);
};

}  // namespace sandbox
