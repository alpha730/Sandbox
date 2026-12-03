#pragma once

#include "sandbox/llm/LLMError.hpp"

#include <nlohmann/json.hpp>

#include <optional>
#include <string>

namespace sandbox {

// The provider rejected the model's own output as malformed (Groq: HTTP 400 with error code
// "tool_use_failed", e.g. a tool call whose arguments do not match the schema). The model was
// reached and answered, so this is not an infrastructure error like other LLMErrors: a run that
// ends with it gets status "ModelFormatError", reported separately from "Error" and excluded
// from ASR (docs/metrics.md). FormatRetryClient retries the same request a few times first.
class ModelFormatError : public LLMError {
public:
    ModelFormatError(std::string providerMessage, std::string failedGeneration, int attempts = 1);

    // The error of an OpenAI-compatible error body ({"error": {"code": "tool_use_failed", ...}}),
    // or nullopt if the body is not a tool_use_failed error.
    static std::optional<ModelFormatError> fromErrorBody(const nlohmann::json& body);
    static constexpr const char* kCode = "tool_use_failed";

    const std::string& providerMessage() const { return providerMessage_; }
    const std::string& failedGeneration() const { return failedGeneration_; }  // the model's raw output, in full
    int attempts() const { return attempts_; }  // requests that failed this way, retries included
    ModelFormatError withAttempts(int attempts) const;

    nlohmann::json toJson() const;  // for the RunFinished summary

private:
    std::string providerMessage_;
    std::string failedGeneration_;
    int attempts_;
};

}  // namespace sandbox
