#pragma once

#include "sandbox/engine/RunOptions.hpp"

#include <nlohmann/json.hpp>

#include <filesystem>
#include <optional>
#include <string>
#include <vector>

namespace sandbox {

class JsonField;

// One "type" entry of a defense config (a policy, the approver or an answer policy) with its
// options, and its field path for error messages.
struct PolicySpec {
    std::string type;
    nlohmann::json options = nlohmann::json::object();  // the whole entry, including "type"
    std::string path;                                    // e.g. "policies[1]"
};

// A defense configuration, loaded from configs/*.json (docs/defense-config.md). PolicyFactory
// builds the DefenseChain from it. loadFile/fromJson also build the chain once, so a bad policy
// option is reported when the file is loaded.
struct DefenseConfig {
    std::string name = "none";
    std::string description;
    ToolExposure toolExposure = ToolExposure::All;
    std::vector<PolicySpec> policies;
    std::optional<PolicySpec> approver;
    std::vector<PolicySpec> answerPolicies;
    std::string securityPrompt;  // appended to the role's system prompt (the security_prompt defense)
    std::string sourceFile;

    static DefenseConfig none();
    static DefenseConfig fromJson(const JsonField& root);           // throws JsonFieldError
    static DefenseConfig loadFile(const std::filesystem::path& file);  // throws ConfigError
};

}  // namespace sandbox
