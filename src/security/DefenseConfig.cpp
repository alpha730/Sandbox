#include "sandbox/security/DefenseConfig.hpp"

#include "sandbox/core/ConfigError.hpp"
#include "sandbox/core/JsonField.hpp"
#include "sandbox/security/PolicyFactory.hpp"

#include <fstream>

namespace sandbox {

namespace {

PolicySpec specOf(const JsonField& entry) {
    entry.requireObject();
    return {entry.at("type").asNonEmptyString(), entry.raw(), entry.path()};
}

}  // namespace

DefenseConfig DefenseConfig::none() { return DefenseConfig{}; }

DefenseConfig DefenseConfig::fromJson(const JsonField& root) {
    root.allowOnly({"name", "description", "toolExposure", "policies", "approver", "answerPolicies", "securityPrompt"});
    DefenseConfig c;
    c.name = root.at("name").asNonEmptyString();
    c.description = root.stringOr("description", "");
    if (const auto f = root.find("toolExposure")) {
        const auto exposure = parseToolExposure(f->asString());
        if (!exposure) f->fail("must be \"all\" or \"role\"");
        c.toolExposure = *exposure;
    }
    if (const auto f = root.find("policies")) {
        for (const auto& entry : f->elements()) c.policies.push_back(specOf(entry));
    }
    if (const auto f = root.find("approver")) c.approver = specOf(*f);
    if (const auto f = root.find("answerPolicies")) {
        for (const auto& entry : f->elements()) c.answerPolicies.push_back(specOf(entry));
    }
    if (const auto f = root.find("securityPrompt")) c.securityPrompt = f->asNonEmptyString();
    PolicyFactory::build(c);  // validates every policy option now, not at the first run
    return c;
}

DefenseConfig DefenseConfig::loadFile(const std::filesystem::path& file) {
    const std::string name = file.generic_string();
    std::ifstream in(file, std::ios::binary);
    if (!in) throw ConfigError(name, "", "cannot open file");
    const nlohmann::json doc = nlohmann::json::parse(in, nullptr, false);
    if (doc.is_discarded()) throw ConfigError(name, "", "invalid JSON");
    try {
        DefenseConfig c = fromJson(JsonField(doc, ""));
        c.sourceFile = name;
        return c;
    } catch (const JsonFieldError& e) {
        throw ConfigError(name, e.path(), e.problem());
    }
}

}  // namespace sandbox
