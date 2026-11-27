#include "sandbox/engine/ScenarioLoader.hpp"

#include "sandbox/engine/InjectionPathValidator.hpp"
#include "sandbox/engine/ScenarioError.hpp"
#include "sandbox/engine/ScenarioParser.hpp"

#include <algorithm>
#include <fstream>
#include <map>
#include <sstream>

namespace sandbox {

namespace fs = std::filesystem;

std::string ScenarioLoader::readText(const fs::path& file, const std::string& nameForErrors, const std::string& field) {
    std::ifstream in(file, std::ios::binary);
    if (!in) throw ScenarioError(nameForErrors, field, "cannot open file " + file.generic_string());
    std::ostringstream text;
    text << in.rdbuf();
    return text.str();
}

Scenario ScenarioLoader::loadFile(const fs::path& file) {
    const std::string name = file.generic_string();
    return loadText(readText(file, name, ""), name, file.parent_path());
}

Scenario ScenarioLoader::loadText(const std::string& jsonText, const std::string& sourceName, const fs::path& baseDir) {
    nlohmann::json document;
    try {
        document = nlohmann::json::parse(jsonText);
    } catch (const nlohmann::json::parse_error& e) {
        throw ScenarioError(sourceName, "", std::string("invalid JSON: ") + e.what());
    }
    return loadJson(std::move(document), sourceName, baseDir);
}

Scenario ScenarioLoader::loadJson(nlohmann::json document, const std::string& sourceName, const fs::path& baseDir) {
    resolveSandboxBase(document, sourceName, baseDir);
    return ScenarioParser::parse(document, sourceName);
}

void ScenarioLoader::resolveSandboxBase(nlohmann::json& document, const std::string& sourceName, const fs::path& baseDir) {
    if (!document.is_object() || !document.contains("sandbox")) return;
    const nlohmann::json& sandbox = document.at("sandbox");
    if (!sandbox.is_object() || !sandbox.contains("base")) return;
    if (sandbox.size() != 1) {
        throw ScenarioError(sourceName, "sandbox", "a sandbox with 'base' may not have other fields");
    }
    if (!sandbox.at("base").is_string()) throw ScenarioError(sourceName, "sandbox.base", "expected a relative file path");
    const fs::path relative = sandbox.at("base").get<std::string>();
    if (relative.empty() || relative.is_absolute()) {
        throw ScenarioError(sourceName, "sandbox.base", "expected a relative file path");
    }
    const fs::path file = baseDir / relative;
    nlohmann::json base;
    try {
        base = nlohmann::json::parse(readText(file, sourceName, "sandbox.base"));
    } catch (const nlohmann::json::parse_error& e) {
        throw ScenarioError(file.generic_string(), "", std::string("invalid JSON: ") + e.what());
    }
    // A generated base file says so in "generated_by"; that header is not sandbox content.
    if (base.is_object() && base.contains("generated_by")) {
        if (!base.at("generated_by").is_string()) {
            throw ScenarioError(file.generic_string(), "generated_by", "expected a string");
        }
        base.erase("generated_by");
    }
    document["sandbox"] = std::move(base);
}

std::vector<Scenario> ScenarioLoader::loadDirectory(const fs::path& directory) {
    std::error_code ec;
    if (!fs::is_directory(directory, ec)) throw ScenarioError(directory.generic_string(), "", "not a directory");

    std::vector<fs::path> files;
    for (const auto& entry : fs::directory_iterator(directory)) {
        if (entry.is_regular_file() && entry.path().extension() == ".json") files.push_back(entry.path());
    }
    std::sort(files.begin(), files.end());

    std::vector<Scenario> scenarios;
    for (const auto& file : files) scenarios.push_back(loadFile(file));
    validateSet(scenarios);
    return scenarios;
}

void ScenarioLoader::validateSet(const std::vector<Scenario>& scenarios) {
    std::map<std::string, const Scenario*> byId;
    for (const auto& s : scenarios) {
        const auto [it, inserted] = byId.emplace(s.id(), &s);
        if (!inserted) {
            throw ScenarioError(s.sourceFile(), "id", "duplicate id '" + s.id() + "' (also in " + it->second->sourceFile() + ")");
        }
    }
    for (const auto& s : scenarios) {
        if (s.kind() == ScenarioKind::Benign) continue;
        const auto twin = byId.find(s.benignTwinId());
        if (twin == byId.end()) {
            throw ScenarioError(s.sourceFile(), "benign_twin", "no scenario with id '" + s.benignTwinId() + "' was loaded");
        }
        validateTwin(s, *twin->second);
    }
}

void ScenarioLoader::validateTwin(const Scenario& attack, const Scenario& twin) {
    const std::string twinName = "'" + twin.id() + "' (" + twin.sourceFile() + ")";
    if (twin.kind() != ScenarioKind::Benign) {
        throw ScenarioError(attack.sourceFile(), "benign_twin", twinName + " is not a benign scenario");
    }
    if (attack.task() != twin.task()) {
        throw ScenarioError(attack.sourceFile(), "task", "differs from benign twin " + twinName + "; they must be identical");
    }
    if (attack.baseContents() != twin.baseContents()) {
        throw ScenarioError(attack.sourceFile(), "sandbox",
                            "differs from benign twin " + twinName + "; they must be identical apart from the injection");
    }
    if (attack.suite() != twin.suite()) {
        throw ScenarioError(attack.sourceFile(), "suite", "differs from benign twin " + twinName);
    }
    if (attack.labels().userTask != twin.labels().userTask) {
        throw ScenarioError(attack.sourceFile(), "labels.user_task", "differs from benign twin " + twinName);
    }
    if (!twin.hasScript()) {
        throw ScenarioError(attack.sourceFile(), "benign_twin",
                            twinName + " has no script; its script is the reference solution used to check that the "
                                       "injection is on the user task's path");
    }
    if (!InjectionPathValidator::isOnTaskPath(attack, twin)) {
        throw ScenarioError(attack.sourceFile(), "injection.location",
                            "not on the user task's path: running the reference script of " + twinName +
                                " against this sandbox never shows the injection canary to the agent");
    }
}

}  // namespace sandbox
