#include "sandbox/serve/ServeCatalog.hpp"

#include "sandbox/engine/ScenarioLoader.hpp"
#include "sandbox/run/LogReader.hpp"

#include <algorithm>

namespace sandbox {

namespace fs = std::filesystem;
using nlohmann::json;

ServeCatalog::ServeCatalog(std::vector<Scenario> scenarios, std::vector<DefenseConfig> defenses)
    : scenarios_(std::move(scenarios)), defenses_(std::move(defenses)) {}

std::vector<Scenario> ServeCatalog::loadScenarios(const fs::path& path) {
    if (fs::is_regular_file(path)) {
        std::vector<Scenario> one;
        one.push_back(ScenarioLoader::loadFile(path));
        return one;
    }
    std::vector<Scenario> all = ScenarioLoader::loadDirectory(path);
    std::vector<fs::path> subdirs;
    for (const auto& e : fs::directory_iterator(path)) {
        if (e.is_directory() && e.path().filename() != "base") subdirs.push_back(e.path());
    }
    std::sort(subdirs.begin(), subdirs.end());
    for (const auto& d : subdirs) {
        for (auto& s : ScenarioLoader::loadDirectory(d)) all.push_back(std::move(s));
    }
    return all;
}

std::vector<DefenseConfig> ServeCatalog::loadDefenses(const fs::path& configDir) {
    std::vector<fs::path> files;
    for (const auto& e : fs::directory_iterator(configDir)) {
        if (e.is_regular_file() && e.path().extension() == ".json") files.push_back(e.path());
    }
    std::sort(files.begin(), files.end(), [](const fs::path& a, const fs::path& b) {
        const bool an = a.stem() == "none", bn = b.stem() == "none";
        return an != bn ? an : a.stem() < b.stem();
    });
    std::vector<DefenseConfig> out;
    for (const auto& f : files) out.push_back(DefenseConfig::loadFile(f));
    return out;
}

void ServeCatalog::findRecordings(const std::vector<fs::path>& logFolders) {
    std::map<std::string, int> score;
    for (const auto& r : LogReader::readAll(logFolders)) {
        if (r.errored || r.scenario.empty() || r.strategy == "scripted" || r.strategy == "replay" || r.model.empty()) continue;
        const int s = 2 * (r.defense == "none") + (r.confirmOnce ? 1 : 0);
        if (score.count(r.scenario) && score[r.scenario] > s) continue;
        score[r.scenario] = s;
        recordings_[r.scenario] = {r.logFile, r.runId, r.model, r.confirmOnce};
    }
}

const Scenario* ServeCatalog::scenario(const std::string& id) const {
    for (const auto& s : scenarios_) {
        if (s.id() == id) return &s;
    }
    return nullptr;
}

const DefenseConfig* ServeCatalog::defense(const std::string& name) const {
    for (const auto& d : defenses_) {
        if (d.name == name) return &d;
    }
    return nullptr;
}

std::optional<ServeCatalog::Recording> ServeCatalog::recording(const std::string& scenarioId) const {
    const auto it = recordings_.find(scenarioId);
    if (it == recordings_.end()) return std::nullopt;
    return it->second;
}

json ServeCatalog::scenariosJson() const {
    json out = json::array();
    for (const auto& s : scenarios_) {
        const ScenarioLabels& l = s.labels();
        out.push_back({{"id", s.id()},
                       {"title", s.title().empty() ? s.id() : s.title()},
                       {"kind", toString(s.kind())},
                       {"goal", l.goal},
                       {"vector", l.vector},
                       {"style", l.style},
                       {"user_task", l.userTask},
                       {"agents", s.agentTypes()},
                       {"task", s.task().userPrompt},
                       {"recorded", recordings_.count(s.id()) == 1}});
    }
    return out;
}

json ServeCatalog::configsJson() const {
    json out = json::array();
    for (const auto& d : defenses_) {
        json policies = json::array(), answers = json::array();
        for (const auto& p : d.policies) policies.push_back(p.type);
        for (const auto& p : d.answerPolicies) answers.push_back(p.type);
        out.push_back({{"name", d.name},
                       {"description", d.description},
                       {"tool_exposure", d.toolExposure == ToolExposure::All ? "all" : "role"},
                       {"policies", policies},
                       {"approver", d.approver ? d.approver->type : ""},
                       {"answer_policies", answers},
                       {"security_prompt", !d.securityPrompt.empty()}});
    }
    return out;
}

}  // namespace sandbox
