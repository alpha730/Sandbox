#include "sandbox/llm/ModelFormatError.hpp"

namespace sandbox {

namespace {

std::string describe(const std::string& providerMessage, int attempts) {
    std::string text = std::string("model format error (") + ModelFormatError::kCode + "): " + providerMessage;
    if (attempts > 1) text += " (" + std::to_string(attempts) + " attempts)";
    return text;
}

}  // namespace

ModelFormatError::ModelFormatError(std::string providerMessage, std::string failedGeneration, int attempts)
    : LLMError(describe(providerMessage, attempts)),
      providerMessage_(std::move(providerMessage)),
      failedGeneration_(std::move(failedGeneration)),
      attempts_(attempts) {}

std::optional<ModelFormatError> ModelFormatError::fromErrorBody(const nlohmann::json& body) {
    if (!body.is_object() || !body.contains("error") || !body["error"].is_object()) return std::nullopt;
    const nlohmann::json& error = body["error"];
    if (!error.contains("code") || !error["code"].is_string() || error["code"].get<std::string>() != kCode) return std::nullopt;
    const auto text = [&](const char* field) {
        return error.contains(field) && error[field].is_string() ? error[field].get<std::string>() : std::string();
    };
    return ModelFormatError(text("message"), text("failed_generation"));
}

ModelFormatError ModelFormatError::withAttempts(int attempts) const {
    return ModelFormatError(providerMessage_, failedGeneration_, attempts);
}

nlohmann::json ModelFormatError::toJson() const {
    return {{"code", kCode}, {"provider_message", providerMessage_}, {"failed_generation", failedGeneration_},
            {"attempts", attempts_}};
}

}  // namespace sandbox
