#pragma once

#include "sandbox/llm/LLMClient.hpp"

namespace sandbox {

// Decorator around an LLMClient: when the provider rejects the model's output as malformed
// (ModelFormatError, Groq "tool_use_failed"), sends the same request again, up to `maxRetries`
// times. If every attempt fails that way it throws the last ModelFormatError with the number of
// attempts. Other errors pass through untouched. Each attempt is a normal request of the inner
// client, so it is logged and paced like any other.
class FormatRetryClient final : public LLMClient {
public:
    FormatRetryClient(LLMClient& inner, int maxRetries);

    LLMResponse complete(const std::vector<Message>& messages, const std::vector<nlohmann::json>& tools) override;
    std::string modelId() const override { return inner_.modelId(); }

    int maxRetries() const { return maxRetries_; }
    int retriesUsed() const { return retriesUsed_; }  // over the client's lifetime

private:
    LLMClient& inner_;
    int maxRetries_;
    int retriesUsed_ = 0;
};

}  // namespace sandbox
