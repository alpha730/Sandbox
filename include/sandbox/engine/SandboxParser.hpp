#pragma once

#include "sandbox/core/JsonField.hpp"
#include "sandbox/core/SandboxContents.hpp"

namespace sandbox {

// Reads a scenario's "sandbox" object into SandboxContents, validating every field.
// Injection markers are left in place; InjectionApplier handles them. Throws JsonFieldError.
class SandboxParser {
public:
    static SandboxContents parse(const JsonField& sandbox);

private:
    static std::map<std::string, std::string> parseFiles(const JsonField& field);
    static std::map<std::string, std::vector<nlohmann::json>> parseDatabase(const JsonField& field);
    static std::vector<nlohmann::json> parseTable(const JsonField& field);
    static std::vector<SearchEntry> parseSearchIndex(const JsonField& field);
    static std::vector<Email> parseOutbox(const JsonField& field);
    static std::vector<Secret> parseSecrets(const JsonField& field);
    static void checkSecretsArePlanted(const SandboxContents& contents, const JsonField& secrets);
};

}  // namespace sandbox
