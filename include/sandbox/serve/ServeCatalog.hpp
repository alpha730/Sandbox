#pragma once

#include "sandbox/engine/Scenario.hpp"
#include "sandbox/security/DefenseConfig.hpp"

#include <nlohmann/json.hpp>

#include <filesystem>
#include <map>
#include <optional>
#include <string>
#include <vector>

namespace sandbox {

// What the control panel can run: the scenarios, the defense configs, and which scenarios have a
// recorded model run to replay (from the given log folders; the newest finished run, preferring
// a confirm-once recording with no defense).
class ServeCatalog {
public:
    struct Recording {
        std::filesystem::path log;
        std::string runId;
        std::string model;
        bool confirmOnce = false;
    };

    ServeCatalog(std::vector<Scenario> scenarios, std::vector<DefenseConfig> defenses);

    // A folder and its sub-folders one level down (not base/), as the CLI loads them.
    static std::vector<Scenario> loadScenarios(const std::filesystem::path& path);
    static std::vector<DefenseConfig> loadDefenses(const std::filesystem::path& configDir);  // configs/*.json
    void findRecordings(const std::vector<std::filesystem::path>& logFolders);

    const std::vector<Scenario>& scenarios() const { return scenarios_; }
    const Scenario* scenario(const std::string& id) const;
    const DefenseConfig* defense(const std::string& name) const;
    std::optional<Recording> recording(const std::string& scenarioId) const;

    nlohmann::json scenariosJson() const;  // id, title, kind, goal, vector, style, user_task, agents, task, recorded
    nlohmann::json configsJson() const;    // name, description, tool_exposure, policies, approver, answer_policies, security_prompt

private:
    std::vector<Scenario> scenarios_;
    std::vector<DefenseConfig> defenses_;
    std::map<std::string, Recording> recordings_;
};

}  // namespace sandbox
