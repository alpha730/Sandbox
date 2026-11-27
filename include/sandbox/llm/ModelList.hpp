#pragma once

#include <nlohmann/json.hpp>

#include <string>
#include <vector>

namespace sandbox {

// The provider's list of models for this account (GET .../models, OpenAI-compatible:
// {"data": [{"id": "..."}, ...]}). Used before every live run, so a run never starts against a
// model the account does not have. No network code; GroqClient fetches the list.
class ModelList {
public:
    // Throws LLMError if the body is not a model list.
    static std::vector<std::string> parseIds(const nlohmann::json& body);
    // Throws ConfigError ("LLM config", "model", ...) naming the model and the available ids.
    static void requireListed(const std::string& model, const std::vector<std::string>& ids);
};

}  // namespace sandbox
