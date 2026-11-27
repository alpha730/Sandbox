#include "sandbox/llm/ModelList.hpp"

#include "sandbox/core/ConfigError.hpp"
#include "sandbox/core/TextUtil.hpp"
#include "sandbox/llm/LLMError.hpp"

#include <algorithm>

namespace sandbox {

std::vector<std::string> ModelList::parseIds(const nlohmann::json& body) {
    if (!body.is_object() || !body.contains("data") || !body.at("data").is_array()) {
        throw LLMError("model list response has no \"data\" array");
    }
    std::vector<std::string> ids;
    for (const auto& entry : body.at("data")) {
        if (entry.is_object() && entry.contains("id") && entry.at("id").is_string()) ids.push_back(entry.at("id").get<std::string>());
    }
    std::sort(ids.begin(), ids.end());
    return ids;
}

void ModelList::requireListed(const std::string& model, const std::vector<std::string>& ids) {
    if (std::find(ids.begin(), ids.end(), model) != ids.end()) return;
    throw ConfigError("LLM config", "model",
                      "model '" + model + "' is not in this account's model list; available: " + text::join(ids, ", "));
}

}  // namespace sandbox
